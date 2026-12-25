package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.navigation.ChatsRoute
import dev.kyralabs.pingogram.core.ui.component.ContentSheet
import dev.kyralabs.pingogram.core.ui.component.DeleteChatDialog
import dev.kyralabs.pingogram.core.ui.component.EmptyState
import dev.kyralabs.pingogram.core.ui.component.HideNavigationBar
import dev.kyralabs.pingogram.core.ui.component.LoadingIndicatorDelay
import dev.kyralabs.pingogram.core.ui.component.LocalBookmarksLauncher
import dev.kyralabs.pingogram.core.ui.component.PullRevealState
import dev.kyralabs.pingogram.core.ui.component.ScrollToTopOnReselect
import dev.kyralabs.pingogram.core.ui.component.floatingToolbarInsets
import dev.kyralabs.pingogram.core.ui.component.listRowInset
import dev.kyralabs.pingogram.core.ui.component.plusBottom
import dev.kyralabs.pingogram.core.ui.component.plusSides
import dev.kyralabs.pingogram.core.ui.component.rememberPullRevealState
import dev.kyralabs.pingogram.core.ui.component.rememberScrollingListState
import dev.kyralabs.pingogram.core.ui.component.rememberSelectionBack
import dev.kyralabs.pingogram.core.ui.component.screenContentWindowInsets
import dev.kyralabs.pingogram.core.ui.component.sidesOnly
import dev.kyralabs.pingogram.core.ui.component.withTop
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialButton as Button
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialSnackbarHost as SnackbarHost
import dev.kyralabs.pingogram.core.ui.glass.GlassSettings
import dev.kyralabs.pingogram.core.ui.glass.LocalGlassBackdrop
import dev.kyralabs.pingogram.core.ui.glass.glassAuroraBackground
import dev.kyralabs.pingogram.core.ui.glass.glassBackdropSource
import dev.kyralabs.pingogram.core.ui.glass.glassContentSource
import dev.kyralabs.pingogram.core.ui.glass.rememberGlassBackdrop
import dev.kyralabs.pingogram.core.ui.illustration.Illustrations
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.preview.PingogramVariantPreviews
import dev.kyralabs.pingogram.core.ui.text.errorText
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.feature.chats.R
import dev.kyralabs.pingogram.feature.chats.navigation.ChatListHeaderActions
import dev.kyralabs.pingogram.feature.chats.navigation.LocalChatRowFocus
import dev.kyralabs.pingogram.feature.chats.navigation.rowFocus
import dev.kyralabs.pingogram.feature.chats.navigation.rowFocusList
import dev.kyralabs.pingogram.feature.chats.ui.preview.ChatListPreviewData
import dev.kyralabs.pingogram.feature.chats.ui.preview.ChatListPreviewStates
import kotlin.time.Duration.Companion.seconds
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * A chat list (`REQUIREMENTS.md` FR-L1–L5, FR-L8, FR-L9; `docs/DESIGN_SYSTEM.md` §6): the Chats tab, under its large
 * header that collapses as the list scrolls ([ChatListTopBar]: its status line from [summary], its search and account
 * buttons from [headerActions]), or the archive under a small, pinned top bar ([ArchiveTopBar]); then the chats, each
 * with its swipe actions
 * ([ChatRow]), below the archive row on the main list. The bar sits on `surfaceContainer` and the list on a rounded
 * `surface` sheet below it ([ContentSheet]), which the rows scroll in.
 *
 * - **Insets**: on the Chats tab the list draws behind the floating navigation bar and ends clear of it
 *   ([screenContentWindowInsets]); the archive, pushed on top of the tab where the bar hides, keeps clear of the system
 *   bars only. On medium and wider windows the rows keep a comfortable width, centered.
 * - **Paging**: it reports whether its end is within [LOAD_MORE_THRESHOLD] rows, so more chats load.
 * - **Folders**: selecting another folder slides that folder's list in from the side of its tab, where the user left
 *   it, or at its top the first time ([rememberShownList]); swiping the list, where the user chose it, pulls the
 *   folder beside it in with the finger ([folderSwipe], its first page loaded ahead: [neighbours]).
 * - **Selection mode**: the floating navigation bar steps aside ([HideNavigationBar]) for the [SelectionToolbar] in
 *   its place, and the list ends clear of the toolbar on every window size. Back (predictive, with the toolbar
 *   following the gesture) and the top bar's close button leave it.
 * - **Back to the top** (Chats tab only): tapping the Chats tab while it is selected scrolls the list back to its top
 *   ([ScrollToTopOnReselect]).
 * - **New chat**: the app shell's button beside the floating navigation bar or in the rail's header
 *   (`newChatButtonTransform`); "No chats yet" has a button for the same screen. Nothing is drawn behind the
 *   floating bar: the list scrolls under it as it is.
 * - **Snackbars** show above the floating bar or toolbar; the delete confirmation is a dialog ([DeleteChatDialog]).
 * - **Open chat**: beside the conversation of [openChatId] (the list pane on expanded windows), that chat's row looks
 *   and reads as selected ([ChatListItem]); not in selection mode, whose own selection the toolbar acts on.
 * - **Header**: [header] shows at the top of the sheet, above the list, which does not scroll it away: the request to
 *   allow notifications ([NotificationPromptHost]) on the Chats tab.
 * - **Stories**: [stories], where there are any, is the list's first row, above the archive row, and scrolls away with
 *   the chats: the story rings on the Chats tab (`StoryRingsRow`). One item of the list, so scrolling the chats costs
 *   what it did. A row that appears above the first one while the list shows its top is scrolled into view.
 * - **Archive row**: full or compact, its menu and swipe set its style ([ChatListEvent.SetArchiveRowStyle]); hidden,
 *   the top bar opens the archive. The archive's own top bar opens its settings.
 * - **Folder tabs**: on the Chats tab, a bar floating over the top of the list's sheet ([FolderBar], owner decision
 *   2026-11-13), which the lists start below and scroll and slide under, and which stays where it is whether the
 *   header is expanded or collapsed. A long press opens a tab's menu, "Mark all as read" and, with [onEditFolder],
 *   "Edit folder".
 */
@Composable
internal fun ChatListScreen(
    state: ChatListUiState,
    onEvent: (ChatListEvent) -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    listState: LazyListState = rememberScrollingListState(),
    listStates: FolderListStates = rememberFolderListStates(listState, state.selectedFolderId),
    onBack: () -> Unit = {},
    openChatId: Long? = null,
    header: @Composable () -> Unit = {},
    stories: (@Composable (Modifier) -> Unit)? = null,
    onEditFolder: ((folderId: Int?) -> Unit)? = null,
    summary: () -> ChatListSummary = { ChatListSummary() },
    headerActions: ChatListHeaderActions? = null,
    neighbours: () -> FolderNeighbourLists = { FolderNeighbourLists() },
) {
    val selection = state.selection
    HideNavigationBar(hidden = selection != null)
    val backProgress = rememberSelectionBack(enabled = selection != null) { onEvent(ChatListEvent.ClearSelection) }
    // Stage 1.1 (owner direction): at rest the header is the small title. Pulling down
    // at the list's top expands it to the large title and reveals the Downloads /
    // Bookmarks shortcuts at the same time, 1:1 with the finger; scrolling up closes
    // both. Stage 4.0: the pull's progress is read only in graphics layers (title
    // morph, shortcuts, body translation) — no layout value moves per pull frame.
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val pullReveal =
        rememberPullRevealState(
            titleRangePx = { -scrollBehavior.state.heightOffsetLimit },
            canReveal = {
                val list = listStates.ofFolder(state.selectedFolderId)
                state.kind == ChatListKind.Chats &&
                    (list == null || (list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0))
            },
        )
    // Return to the small title on a folder switch.
    LaunchedEffect(state.selectedFolderId, state.kind) {
        pullReveal.close()
    }
    val folderSwitch = remember { FolderSwitch() }
    // Stage 2.6 floating layer: the body (list scrolling full-height under
    // the header) is recorded; header buttons sample it from the top-bar
    // slot, a sibling outside the recording — as the floating bar does.
    // Stage 3.2 perf: one recording per screen (the list's); the header
    // samples it too instead of recording the whole body a second time.
    val listBackdrop = rememberGlassBackdrop()
    // Stage 8.6 (owner correction: 我说的不是对话栏, 对话栏后面的极光
    // 背景去掉, 对话栏肯定要液态玻璃): the main chat list page drops
    // the default aurora gradient/arcs behind its glass rows.
    // Stage 8.8 (owner: 还是死掉的状态呢, 可是我设置了全局壁纸了呀):
    // a user-set global wallpaper is not the aurora — with one set the
    // page shows it exactly like the contacts page (glassAuroraBackground
    // draws the custom image, rows sample the shell's recorded wallpaper
    // backdrop, sheet keeps the thin veil, list recording carries the
    // wallpaper), so the glass refracts the wallpaper and stays alive.
    // Only with no global wallpaper does the page fall back to the
    // solid theme surface (pure white in light, pure dark in dark) and
    // record its own solid backdrop for the rows to sample. The archive
    // (same screen, pushed destination) and every other page are
    // untouched either way. backgroundUri is snapshot state, so setting
    // or clearing the wallpaper recomposes this page at once.
    val solidPage = state.kind == ChatListKind.Chats && GlassSettings.backgroundUri == null
    val pageSurface = MaterialTheme.colorScheme.surface
    val pageBackdrop = rememberGlassBackdrop()
    val inheritedBackdrop = LocalGlassBackdrop.current
    val insets = contentWindowInsets(state.kind, selectionMode = selection != null)
    // Equal while only the rows change: the bar then skips.
    val topBar = state.topBar
    // Stage 4.7 (owner recording, tab switches): the page root paints
    // its own opaque background. Relying on the shell's aurora behind
    // the NavHost left this destination transparent, so while NavHost
    // composed the incoming and outgoing tabs together the old tab
    // showed through the gaps and thin sheet veil as a ghost. Stage
    // 8.6/8.8: on the main chat list with no global wallpaper that
    // opaque root is the solid theme surface instead of the aurora —
    // no gradient, no arcs — and the recorded solid layer inside it is
    // what the page's liquid glass refracts. With a global wallpaper
    // (and on the archive) the root is the shared aurora/wallpaper
    // background and the glass samples the shell's recording of it.
    Box(if (solidPage) modifier.background(pageSurface) else modifier.glassAuroraBackground()) {
        if (solidPage) {
            // The solid scene the rows refract: recorded full-page at
            // the same origin as the content above it, painted in the
            // same surface colour as the root, so sampled scene and
            // visible scene match (the floating bar's relationship).
            Box(Modifier.fillMaxSize().glassBackdropSource(pageBackdrop).background(pageSurface))
        }
        CompositionLocalProvider(
            LocalGlassBackdrop provides if (solidPage) pageBackdrop else inheritedBackdrop,
        ) {
        Scaffold(
            modifier = Modifier.nestedScroll(pullReveal.connection),
            // The sheet paints the top bar's container around itself (ContentSheet), so nothing lies under it; the
            // content keeps the color it had on that container.
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
            topBar = {
              CompositionLocalProvider(LocalGlassBackdrop provides listBackdrop) {
                // Stage 1.2: the pull shortcuts overlay the expanded header's
                // subtitle row (same line, end-aligned) instead of stacking a
                // separate row under it, so the pull stays short.
                Box {
                    ChatListScreenTopBar(
                        topBar, scrollBehavior, onEvent, onBack, summary, headerActions,
                        morphFraction = { pullReveal.fraction },
                    )
                    if (state.kind == ChatListKind.Chats) {
                        // On the expanded header's subtitle line, following
                        // the reveal 1:1 in the draw phase.
                        val density = androidx.compose.ui.platform.LocalDensity.current
                        val collapsedPx = with(density) { MaterialTheme.sizes.denseTopAppBar.toPx() } +
                            androidx.compose.foundation.layout.WindowInsets.statusBars.getTop(density)
                        PullRevealRow(
                            state = pullReveal,
                            onOpenDownloads = { headerActions?.openDownloads?.invoke() },
                            onOpenBookmarks = LocalBookmarksLauncher.current,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .graphicsLayer {
                                    translationY = pullReveal.revealPx + collapsedPx - 44.dp.toPx()
                                },
                        )
                    }
                }
              }
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = insets,
        ) { innerPadding ->
          // Stage 4.0: the body translates down by the reveal in its
          // graphics layer; its layout, viewport and backdrop recording
          // never resize during the pull.
          Box(
              Modifier
                  .fillMaxSize()
                  .graphicsLayer { translationY = pullReveal.revealPx },
          ) {
            ChatListBody(
                state,
                onEvent,
                listStates,
                innerPadding,
                openChatId,
                folderSwitch,
                neighbours,
                header,
                stories,
                onEditFolder,
                listBackdrop,
                pullReveal,
            )
          }
        }
        }
        // Stage 4.1: the selection toolbar is a glass pill sampling the
        // recorded list rows, the folder bar's exact source and position.
        CompositionLocalProvider(LocalGlassBackdrop provides listBackdrop) {
            SelectionToolbarHost(
                selection = selection,
                backProgress = { backProgress.value },
                onAction = { onEvent(ChatListEvent.SelectionAction(it)) },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
    state.deleteDialog?.let { dialog ->
        DeleteChatDialog(
            dialog = dialog,
            onConfirm = { onEvent(ChatListEvent.ConfirmDelete(it)) },
            onDismiss = { onEvent(ChatListEvent.DismissDelete) },
        )
    }
    // Stage 7.3: the add-to-folder sheet of the selection toolbar, over selection mode.
    state.addToFolder?.let { sheet ->
        AddToFolderSheet(state = sheet, onEvent = onEvent)
    }
}

/**
 * The bottom the list keeps clear of: on the Chats tab the floating navigation bar's, in selection mode the selection
 * toolbar's in its place; the archive, pushed on top of the tab where the bar hides, only the system bars'.
 */
@Composable
private fun contentWindowInsets(
    kind: ChatListKind,
    selectionMode: Boolean,
): WindowInsets {
    val insets =
        when (kind) {
            ChatListKind.Chats -> screenContentWindowInsets()
            ChatListKind.Archive -> ScaffoldDefaults.contentWindowInsets
        }
    return if (selectionMode) insets.union(floatingToolbarInsets()) else insets
}

/**
 * The list of the folder shown ([rememberShownList]) on its sheet, sliding to another folder's on a folder switch
 * ([folderSwitch]), with the list it slides against beside it while it moves ([FolderCompanion]: [neighbours] under a
 * swipe). Its own composable, which skips while its arguments stay the same: the `Scaffold` composes its content again
 * whenever it measures it anew, e.g. when the connection pill changes the top bar's height, and those frames stop here.
 * On the Chats tab the folder tabs float over the top of the sheet ([FolderBar]); the lists' padding leaves room for
 * them, read in the layout phase ([FolderBarSpace]), so the bar's height never composes a list again.
 *
 * Each folder's list is movable content of its own, with its own list state ([FolderListStates]): when a swipe lands
 * or a tab is tapped, the two lists change places (the shown one and the companion) without either composing its rows
 * again, and a folder's list keeps where it was scrolled. The shown folder's list, and only it, asks for more chats
 * ([FolderListArgs.active]) and scrolls back to its top when the Chats tab is tapped again ([ScrollToTopOnReselect]).
 */
@Suppress("LongParameterList") // State, events, list, padding, open chat, folder switch, neighbours, slots, tabs.
@Composable
private fun ChatListBody(
    uiState: ChatListUiState,
    onEvent: (ChatListEvent) -> Unit,
    listStates: FolderListStates,
    innerPadding: PaddingValues,
    openChatId: Long?,
    folderSwitch: FolderSwitch,
    neighbours: () -> FolderNeighbourLists,
    header: @Composable () -> Unit,
    stories: (@Composable (Modifier) -> Unit)?,
    onEditFolder: ((folderId: Int?) -> Unit)?,
    listBackdrop: dev.kyralabs.pingogram.core.ui.glass.GlassBackdrop,
    pullReveal: PullRevealState,
) {
    val state = rememberShownList(uiState, listStates, folderSwitch)
    val hasStories = stories != null
    val shownListState = listStates.of(state, folderSwitch.positions, hasStories)
    ScrollToTopOnReselect(ChatsRoute, shownListState, enabled = state.kind == ChatListKind.Chats)
    val folderLists = remember { FolderLists() }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val showsTabs = uiState.kind == ChatListKind.Chats && uiState.folderTabs.isNotEmpty()
    val tabsAtBottom = LocalChatSwipes.current.folderTabsAtBottom
    val folderBar = remember { FolderBarSpace() }
    // Stage 8.8: solid only when no global wallpaper is set (see
    // ChatListScreen); with one, sheet/recording match the archive.
    val solidPage = uiState.kind == ChatListKind.Chats && GlassSettings.backgroundUri == null
    val pageSurface = MaterialTheme.colorScheme.surface
    ContentSheet(
        innerPadding.withTop(0.dp),
        Modifier.consumeWindowInsets(innerPadding),
        // Stage 8.6/8.8: on the main chat list with no global
        // wallpaper the sheet is the solid theme surface itself — the
        // gaps between the glass rows show pure surface, no aurora
        // gradient or arcs.
        // Stage 9.3 (owner: 有一块遮挡): with a wallpaper (and on the
        // archive) no veil at all — the stage 4.4 surface 0.10 sheet
        // top edge crossed the header button row as a hard-edged
        // occluding band over the wallpaper. Transparent sheet, the
        // wallpaper is continuous behind title, buttons and rows;
        // the glass rows carry their own tint for contrast.
        color = if (solidPage) pageSurface else Color.Transparent,
        surround = if (solidPage) pageSurface else Color.Transparent,
    ) { sheetPadding ->
        // Leaves room for the folder bar above or below, read in the layout phase (FolderBarSpace).
        // Stage 2.1: extra bottom room so the last rows rest clear of the
        // floating bar instead of under it (owner screenshot: row text
        // showing through the bar). Scrolling rows still pass under the
        // glass, as the bar is meant to refract them.
        val listPadding =
            remember(sheetPadding, showsTabs, tabsAtBottom) {
                (if (showsTabs) folderBar.padding(sheetPadding, tabsAtBottom) else sheetPadding)
                    // Stage 2.6: rows scroll under the floating header; at rest
                    // the first row sits below it (header height in top padding).
                    // Stage 3.1: header box above already reserves innerPadding;
                    // adding it again left the big blank the owner circled.
                    .plusBottom(0.dp)
            }
        Column(Modifier.fillMaxSize()) {
            // Takes no room while it shows nothing. The whole body
            // translates with the pull (stage 4.0), so no offset here.
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(sheetPadding.sidesOnly())
                    .padding(top = innerPadding.calculateTopPadding()),
                Alignment.TopCenter,
            ) { header() }
            Box(Modifier.weight(1f)) {
                // Stage 2.6: the list is recorded; the folder bar floats over
                // it as a sibling sampling that recording, so rows bend at
                // its rim while scrolling (the floating bar's relationship).
                // Stage 8.6/8.8: the recorded list the folder bar,
                // header buttons and selection toolbar refract sits on
                // the solid surface on the main list when no global
                // wallpaper is set (glassContentSource would paint the
                // aurora back into the recording and into the gaps);
                // with a wallpaper (and on the archive) the recording
                // carries the wallpaper via glassContentSource.
                Box(
                    Modifier
                        .fillMaxSize()
                        .then(
                            if (solidPage) {
                                Modifier.glassBackdropSource(listBackdrop).background(pageSurface)
                            } else {
                                Modifier.glassContentSource(listBackdrop)
                            },
                        )
                        .folderSwipe(uiState, folderSwitch, neighbours, onEvent),
                ) {
                    folderLists.of(state.selectedFolderId)(
                        FolderListArgs(
                            state = state,
                            listState = shownListState,
                            contentPadding = listPadding,
                            stories = stories,
                            openChatId = openChatId,
                            onEvent = onEvent,
                            active = true,
                            modifier = Modifier.folderSlide(folderSwitch, isRtl).fillMaxSize(),
                        ),
                    )
                    FolderCompanion(folderSwitch, neighbours, isRtl, shownFolderId = state.selectedFolderId) {
                        companion,
                        modifier,
                        ->
                        folderLists.of(companion.selectedFolderId)(
                            FolderListArgs(
                                state = companion,
                                listState = listStates.of(companion, folderSwitch.positions, hasStories),
                                contentPadding = listPadding,
                                stories = stories,
                                openChatId = openChatId,
                                onEvent = onEvent,
                                active = false,
                                modifier = modifier,
                            ),
                        )
                    }
                }
                // Stage 3: the folder bar was defined but never called after
                // the stage 2.6 floating rework, so the tabs vanished. It
                // floats as a sibling over the recorded list, sampling it.
                if (showsTabs) {
                    CompositionLocalProvider(LocalGlassBackdrop provides listBackdrop) {
                        ChatsFolderBar(
                            state = uiState.folderBar,
                            onEvent = onEvent,
                            onEditFolder = onEditFolder,
                            space = folderBar,
                            sheetPadding = sheetPadding,
                            atBottom = tabsAtBottom,
                            topInset = 0.dp, // stage 3.1: fixed under title, moves down with pull
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BoxScope.ChatsFolderBar(
    state: FolderBarState,
    onEvent: (ChatListEvent) -> Unit,
    onEditFolder: ((folderId: Int?) -> Unit)?,
    space: FolderBarSpace,
    sheetPadding: PaddingValues,
    atBottom: Boolean = false,
    topInset: Dp = 0.dp,
) {
    // The same modifier while the padding is: the bar then skips when only the rows change.
    val barModifier =
        remember(sheetPadding, atBottom, topInset) {
            if (atBottom) {
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(sheetPadding.sidesOnly())
                    .padding(bottom = sheetPadding.calculateBottomPadding())
            } else {
                Modifier.padding(sheetPadding.sidesOnly()).padding(top = topInset)
            }
        }
    FolderBar(state, onEvent, onEditFolder, space, barModifier, atBottom = atBottom)
}

/**
 * The story rings ([stories]) and the archive row ([archive], read in the row; none without), then the chats ([items])
 * with the entries of [communities] among them ([chatsWithCommunities]), keyed by id, and the locked chats' row while
 * [hasLockedChats]. It takes only what its rows show, and its rows read nothing of the whole list but the [selection]
 * and the open chat, so a change elsewhere (the archive row's count, the connection) does not run every row again. Each
 * row animates to its new place when the order changes and fades out when it leaves (archived, deleted). Outside
 * selection mode, [openChatId]'s row is open. While it is the list shown ([active]), it reports to
 * [ChatListEvent.NearEndChanged] whether the end is within [LOAD_MORE_THRESHOLD] rows: at once, on every change, afresh
 * for another folder, and false when the list leaves the screen or stops being shown. A row that comes first while the
 * list shows its top (the rings, the archive row, a chat that moved up or loaded above) is scrolled into view
 * ([KeepTopShown]).
 */
@Suppress("LongParameterList") // The rows, the selection and open chat they show, and the list's state and padding.
@Composable
internal fun ChatList(
    items: ImmutableList<ChatListItemModel>,
    pinnedCount: Int,
    communities: ImmutableList<CommunityEntry>,
    archive: (() -> ArchiveEntry?)?,
    hasLockedChats: Boolean,
    selection: ChatSelection?,
    folderId: Int?,
    stories: (@Composable (Modifier) -> Unit)?,
    listState: LazyListState,
    contentPadding: PaddingValues,
    openChatId: Long?,
    active: Boolean,
    onEvent: (ChatListEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val inset = listRowInset()
    val maxWidth = MaterialTheme.sizes.contentMaxWidth - inset * 2
    val rowMotion = MaterialTheme.motionScheme
    LazyColumn(
        modifier = modifier.testTag(CHAT_LIST_TEST_TAG).rowFocusList(LocalChatRowFocus.current, listState, active),
        state = listState,
        contentPadding = remember(contentPadding, inset) { contentPadding.plusSides(inset) },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val archiveRow = archive?.let { ArchiveRowSlot(it, enabled = selection == null) }
        leadingRows(stories, archiveRow, hasPinned = pinnedCount > 0, onEvent) {
            Modifier.listRow(this, maxWidth, rowMotion)
        }
        val row: @Composable LazyItemScope.(
            ChatListItemModel,
            RowSegment?,
            Modifier,
        ) -> Unit = { item, segment, extra ->
            ChatRow(
                item = item,
                selected = selection?.chatIds?.contains(item.id) == true,
                selectionMode = selection != null,
                open = selection == null && item.id == openChatId,
                onEvent = onEvent,
                segment = segment,
                modifier = Modifier.listRow(this, maxWidth, rowMotion).rowFocus(item.id).then(extra),
            )
        }
        chatsWithCommunities(
            items = items,
            communities = communities,
            enabled = selection == null,
            onEvent = onEvent,
            rowModifier = { Modifier.listRow(this, maxWidth, rowMotion) },
            chatRows = { rows, firstIndex ->
                itemsIndexed(rows, key = { _, item -> item.id }, contentType = { _, _ -> CHAT_ROW }) { offset, item ->
                    val index = firstIndex + offset
                    val segment = if (index < pinnedCount) RowSegment(index, pinnedCount) else null
                    row(
                        item,
                        segment,
                        if (item.isSavedMessages) Modifier.testTag(SAVED_MESSAGES_TEST_TAG) else Modifier,
                    )
                }
            },
            chatRow = { item, segment, isLast ->
                row(item, segment, Modifier.groupGap(top = false, bottom = isLast).communityChatInset())
            },
        )
        if (hasLockedChats) lockedChatsRow(selection == null) { Modifier.listRow(this, maxWidth, rowMotion) }
    }
    KeepTopShown(
        listState,
        firstKey = firstRowKey(stories != null, archive != null, pinnedCount, items, communities),
    )
    ReportNearEnd(listState, folderId, active, onEvent)
    ReportShownRows(listState, active, onEvent)
}

/**
 * While the list is the one shown ([active]), tells [onEvent] whether its end is within [LOAD_MORE_THRESHOLD] rows:
 * at once, on every change, afresh for another folder ([folderId]), and false when it stops.
 */
@Composable
private fun ReportNearEnd(
    listState: LazyListState,
    folderId: Int?,
    active: Boolean,
    onEvent: (ChatListEvent) -> Unit,
) {
    val currentOnEvent by rememberUpdatedState(onEvent)
    LaunchedEffect(listState, folderId, active) {
        if (!active) return@LaunchedEffect
        try {
            snapshotFlow {
                val layout = listState.layoutInfo
                val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
                layout.totalItemsCount > 0 && lastVisible >= layout.totalItemsCount - 1 - LOAD_MORE_THRESHOLD
            }.distinctUntilChanged()
                .collect { currentOnEvent(ChatListEvent.NearEndChanged(it)) }
        } finally {
            // Leaving the screen, or another folder that reports afresh.
            currentOnEvent(ChatListEvent.NearEndChanged(false))
        }
    }
}

/** A row of [scope] at most [maxWidth] wide, animating as the list changes on the [motionScheme]'s springs. */
private fun Modifier.listRow(
    scope: LazyItemScope,
    maxWidth: Dp,
    motionScheme: MotionScheme,
): Modifier =
    with(scope) {
        this@listRow
            .widthIn(max = maxWidth)
            .fillMaxWidth()
            .animateItem(
                fadeInSpec = motionScheme.defaultEffectsSpec(),
                placementSpec = motionScheme.defaultSpatialSpec(),
                fadeOutSpec = motionScheme.fastEffectsSpec(),
            )
    }

/**
 * The empty archive, folder or Chats tab; the Chats tab's has a "New chat" button ([onNewChat]), the screen's next
 * step (`docs/DESIGN_SYSTEM.md` §6, Empty states).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ChatListEmpty(
    kind: ChatListKind,
    isFolder: Boolean,
    onNewChat: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when {
        kind == ChatListKind.Archive -> {
            EmptyState(
                scene = Illustrations.s08,
                title = stringResource(R.string.chat_list_archive_empty_title),
                body = stringResource(R.string.chat_list_archive_empty_body),
                modifier = modifier,
            )
        }

        isFolder -> {
            EmptyState(
                scene = Illustrations.s07,
                title = stringResource(R.string.chat_list_folder_empty_title),
                body = stringResource(R.string.chat_list_folder_empty_body),
                modifier = modifier,
            )
        }

        else -> {
            EmptyState(
                scene = Illustrations.s01,
                title = stringResource(R.string.chat_list_empty_title),
                body = stringResource(R.string.chat_list_empty_body),
                modifier = modifier,
                action = {
                    Button(onClick = onNewChat, shapes = ButtonDefaults.shapes()) {
                        Text(
                            text = stringResource(R.string.new_chat),
                            style = MaterialTheme.typography.labelLargeEmphasized,
                        )
                    }
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ChatListError(
    content: ChatListContent.Error,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    EmptyState(
        scene = Illustrations.s06,
        // A soft shape: errors are no alarm (`docs/DESIGN_SYSTEM.md` §4).
        title = stringResource(R.string.chat_list_error_title),
        body = errorText(content.error),
        modifier = modifier,
        action = {
            Button(onClick = onRetry, shapes = ButtonDefaults.shapes()) {
                Text(
                    text = stringResource(R.string.chat_list_retry),
                    style = MaterialTheme.typography.labelLargeEmphasized,
                )
            }
        },
    )
}

/** How close to its end the list asks for more chats: about a page of rows ahead of the user. */
private const val LOAD_MORE_THRESHOLD = 20

/**
 * How long a list loads its first chats before its loading indicator shows: longer than TDLib takes to open and send
 * them at a start, so nothing animates meanwhile. Other screens keep [LoadingIndicatorDelay].
 */
internal val ChatListLoadingDelay = 1.seconds

private const val CHAT_ROW = "chat"

// The Macrobenchmarks and the Baseline Profile generator (`:benchmark`, `Journeys.kt`) find the list and the row they
// scroll and open by these tags, which `MainActivity` shows as resource ids.
private const val CHAT_LIST_TEST_TAG = "chat_list"
private const val SAVED_MESSAGES_TEST_TAG = "saved_messages"

@PingogramPreviews
@PingogramVariantPreviews
@Composable
private fun ChatListScreenPreview(
    @PreviewParameter(ChatListPreviewStates::class) state: ChatListUiState,
) {
    PingogramPreview {
        ChatListScreen(state = state, onEvent = {}, summary = { ChatListPreviewData.summary }, onEditFolder = {})
    }
}
