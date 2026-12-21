package dev.kyralabs.pingogram.feature.settings.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Transition
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialSnackbarHost as SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kyralabs.pingogram.core.ui.component.LocalBookmarksLauncher
import dev.kyralabs.pingogram.core.ui.component.LocalIsDemo
import dev.kyralabs.pingogram.core.ui.component.TabHeader
import dev.kyralabs.pingogram.core.ui.component.TabHeaderTitle
import dev.kyralabs.pingogram.core.ui.component.screenContentWindowInsets
import dev.kyralabs.pingogram.core.ui.glass.glassAuroraBackground
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.preview.PingogramVariantPreviews
import dev.kyralabs.pingogram.core.ui.text.errorMessage
import dev.kyralabs.pingogram.core.ui.text.isDebuggable
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.core.ui.transition.rememberSeekableSteps
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.feature.settings.ui.home.AccountSwitcher
import dev.kyralabs.pingogram.feature.settings.ui.home.HomeDestination
import dev.kyralabs.pingogram.feature.settings.ui.home.SearchAction
import dev.kyralabs.pingogram.feature.settings.ui.home.SettingsHomeSummaries
import dev.kyralabs.pingogram.feature.settings.ui.home.SettingsHomeViewModel
import dev.kyralabs.pingogram.feature.settings.ui.home.SettingsSearch
import dev.kyralabs.pingogram.feature.settings.ui.home.SettingsSearchBar
import dev.kyralabs.pingogram.feature.settings.ui.home.SettingsSearchResults
import dev.kyralabs.pingogram.feature.settings.ui.home.rememberSettingsSearch
import dev.kyralabs.pingogram.feature.settings.ui.preview.SettingsPreviewData
import kotlinx.coroutines.launch
import dev.kyralabs.pingogram.core.ui.component.morphHeaderRange
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.animation.togetherWith

/**
 * The Settings tab: hoists [SettingsViewModel] and shows its errors in snackbars. A row calls [onOpenPage] with the
 * page it opens; a result of settings search that is a page above one of them, [onOpenSubPage]. [profileSaved] says
 * that Edit profile just saved the profile, shown in a snackbar once: [onProfileSavedShown] clears it. Beside a page
 * on an expanded window, [selection] says which page is open.
 */
@Composable
internal fun SettingsRoute(
    onOpenPage: (SettingsPage) -> Unit,
    modifier: Modifier = Modifier,
    onOpenSubPage: (SettingsSubPage) -> Unit = {},
    selection: SettingsPageSelection? = null,
    profileSaved: Boolean = false,
    onProfileSavedShown: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // The home's values: active sessions, the storage used, the language.
    val homeViewModel: SettingsHomeViewModel = hiltViewModel()
    val summaries by homeViewModel.summaries.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val showErrorDetails = isDebuggable()
    val scope = rememberCoroutineScope()
    val currentOnProfileSavedShown by rememberUpdatedState(onProfileSavedShown)
    LaunchedEffect(profileSaved) {
        if (!profileSaved) return@LaunchedEffect
        // Cleared first, so it shows once; the snackbar outlives this effect, which clearing restarts.
        currentOnProfileSavedShown()
        scope.launch { snackbarHostState.showSnackbar(resources.getString(R.string.settings_profile_saved)) }
    }
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                // Snackbars queue up; later effects must not wait for them.
                is SettingsEffect.ShowError -> {
                    launch { snackbarHostState.showSnackbar(errorMessage(resources, effect.error, showErrorDetails)) }
                }
            }
        }
    }
    SettingsScreen(
        state = state,
        onEvent = viewModel::onEvent,
        onOpenPage = onOpenPage,
        modifier = modifier,
        onOpenSubPage = onOpenSubPage,
        selection = selection,
        snackbarHostState = snackbarHostState,
        summaries = summaries,
    )
}

/**
 * Settings (`REQUIREMENTS.md` FR-S1; `docs/DESIGN_SYSTEM.md` §13.9): the tabs' large header ([TabHeader], as the
 * Chats and Contacts tabs have it) with its search button, which turns it into settings search
 * ([SettingsSearchBar], [SettingsSearchResults]); then Settings home ([SettingsHome]): the logged-in account's card,
 * whose menu switches and adds accounts, the groups of pages with their values ([summaries]), and "Log out" on its own,
 * which asks for confirmation first (FR-A8). In the demo ([LocalIsDemo]) the card says "Demo", no account can be
 * switched or added, and "Leave demo" replaces "Log out" (`docs/adr/0034-demo-mode-for-store-review.md`).
 * The page draws behind the floating navigation bar and ends clear of it ([screenContentWindowInsets]). As the list of
 * a list-detail layout, its page rows are selectable, and the [selection]'s open page reads as selected.
 */
@Suppress("LongParameterList") // The state, its events, the list-detail's selection and the home's values.
@Composable
internal fun SettingsScreen(
    state: SettingsUiState,
    onEvent: (SettingsEvent) -> Unit,
    onOpenPage: (SettingsPage) -> Unit,
    modifier: Modifier = Modifier,
    onOpenSubPage: (SettingsSubPage) -> Unit = {},
    selection: SettingsPageSelection? = null,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    summaries: SettingsHomeSummaries = SettingsHomeSummaries(),
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val search = rememberSettingsSearch()
    // Closing search (back, or the bar's back) is an instant opaque swap
    // (stage 4.0: no crossfade of two translucent pages); the seekable
    // steps still route the predictive back gesture to it.
    val searching =
        rememberSeekableSteps(
            current = search.isOpen,
            backTo = false.takeIf { search.isOpen },
            key = { it },
            onBack = search::close,
        ).transition
    val onOpen = homeOpener(onOpenPage, onOpenSubPage)
    Scaffold(
        modifier = modifier.glassAuroraBackground().nestedScroll(scrollBehavior.nestedScrollConnection).testTag(SETTINGS_HOME_TEST_TAG),
        // The page's color, which the transparent top bar shares.
        containerColor = settingsPageColor(),
        // The tabs' large header, morphing in the draw phase as the page
        // scrolls (stage 4.0, as Chats/Contacts pull): layout height fixed,
        // the body reserves the morph range at its top. Search swaps in
        // the same frame. No whole-screen recording (stage 3.2 perf).
        topBar = { SettingsHomeTopBar(searching, search, scrollBehavior) },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        // The floating navigation bar covers the bottom of top-level screens.
        contentWindowInsets = screenContentWindowInsets(),
    ) { innerPadding ->
      Box(Modifier.fillMaxSize()) {
        // Without headings between them the groups sit closer, as in the account menus.
        SettingsContent(innerPadding, groupSpacing = MaterialTheme.spacing.medium) {
            // Home and the results swap in one opaque frame (stage 4.0).
            searching.AnimatedContent(
                modifier = Modifier.fillMaxWidth(),
                transitionSpec = {
                    androidx.compose.animation.EnterTransition.None togetherWith
                        androidx.compose.animation.ExitTransition.None
                },
                contentAlignment = Alignment.TopCenter,
            ) { open ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        // Reserve the morphing header's expanded room at the
                        // top of the scroll content; it scrolls away as the
                        // title collapses into the dense row.
                        .padding(top = if (open) 0.dp else morphHeaderRange(withSubtitle = false)),
                    verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium),
                ) {
                    if (open) {
                        SettingsSearchResults(search.query.text.toString(), summaries, onOpen)
                    } else {
                        SettingsHome(state, onEvent, onOpen, selection, summaries)
                    }
                }
            }
        }
      }
    }
    if (state.isLogOutDialogOpen) {
        LogOutDialog(
            onConfirm = { onEvent(SettingsEvent.ConfirmLogOut) },
            onDismiss = { onEvent(SettingsEvent.DismissLogOut) },
            isDemo = LocalIsDemo.current,
        )
    }
}

/** The tab's large header, or the search bar while [searching], swapping in one frame. */
@Composable
private fun SettingsHomeTopBar(
    searching: Transition<Boolean>,
    search: SettingsSearch,
    scrollBehavior: TopAppBarScrollBehavior,
) {
    searching.AnimatedContent(
        transitionSpec = {
            androidx.compose.animation.EnterTransition.None togetherWith
                androidx.compose.animation.ExitTransition.None
        },
        contentAlignment = Alignment.TopCenter,
    ) { open ->
        if (open) {
            SettingsSearchBar(search.query, focus = search.focusOnShow, onClose = search::close)
        } else {
            TabHeader(
                scrollBehavior = scrollBehavior,
                title = { style -> TabHeaderTitle(stringResource(R.string.settings_title), style) },
                actions = { SearchAction(onClick = search::open) },
                morphTitle = true,
                morphFraction = { 1f - scrollBehavior.state.collapsedFraction },
            )
        }
    }
}

/** Opens where an entry of the home leads: a page, a page above one ([onOpenSubPage]), Bookmarks. */
@Composable
private fun homeOpener(
    onOpenPage: (SettingsPage) -> Unit,
    onOpenSubPage: (SettingsSubPage) -> Unit,
): (HomeDestination) -> Unit {
    val onOpenBookmarks = LocalBookmarksLauncher.current
    return { destination ->
        when (destination) {
            is HomeDestination.Page -> onOpenPage(destination.page)
            HomeDestination.Bookmarks -> onOpenBookmarks?.invoke()
            is HomeDestination.SubPage -> onOpenSubPage(destination.subPage)
        }
    }
}

@PingogramPreviews
@PingogramVariantPreviews
@Composable
private fun SettingsScreenPreview() {
    PingogramPreview { SettingsScreen(state = SettingsPreviewData.content, onEvent = {}, onOpenPage = {}) }
}

@Preview(name = "Expanded", widthDp = 840, heightDp = 891)
@Composable
private fun SettingsScreenExpandedPreview() {
    PingogramPreview { SettingsScreen(state = SettingsPreviewData.content, onEvent = {}, onOpenPage = {}) }
}

@PingogramPreviews
@Composable
private fun SettingsScreenOtherAccountsPreview() {
    PingogramPreview { SettingsScreen(state = SettingsPreviewData.withOtherAccounts, onEvent = {}, onOpenPage = {}) }
}

@PingogramPreviews
@Composable
private fun SettingsScreenNoAccountPreview() {
    PingogramPreview { SettingsScreen(state = SettingsUiState(), onEvent = {}, onOpenPage = {}) }
}

@PingogramPreviews
@Composable
private fun SettingsScreenLogOutDialogPreview() {
    PingogramPreview {
        SettingsScreen(
            state = SettingsPreviewData.content.copy(isLogOutDialogOpen = true),
            onEvent = {},
            onOpenPage = {},
        )
    }
}

@PingogramPreviews
@Composable
private fun SettingsScreenLoggingOutPreview() {
    PingogramPreview {
        SettingsScreen(state = SettingsPreviewData.content.copy(isLoggingOut = true), onEvent = {}, onOpenPage = {})
    }
}

/** The Settings tab's home, for the Baseline Profile's journeys. */
internal const val SETTINGS_HOME_TEST_TAG = "settings_home"
