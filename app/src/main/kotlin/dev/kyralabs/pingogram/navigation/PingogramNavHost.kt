package dev.kyralabs.pingogram.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import dev.kyralabs.pingogram.MainActivityUiState
import dev.kyralabs.pingogram.PageToOpen
import dev.kyralabs.pingogram.core.domain.model.LinkTarget
import dev.kyralabs.pingogram.core.navigation.AuthRoute
import dev.kyralabs.pingogram.core.navigation.ChatRoute
import dev.kyralabs.pingogram.core.navigation.MainGraph
import dev.kyralabs.pingogram.core.navigation.ProxyRoute
import dev.kyralabs.pingogram.core.navigation.WidgetChatPickerRoute
import dev.kyralabs.pingogram.core.navigation.WidgetReplyRoute
import dev.kyralabs.pingogram.core.ui.theme.pageEnter
import dev.kyralabs.pingogram.core.ui.theme.pageExit
import dev.kyralabs.pingogram.core.ui.theme.pagePopEnter
import dev.kyralabs.pingogram.core.ui.theme.pagePopExit
import dev.kyralabs.pingogram.core.ui.transition.ProvideNavAnimatedVisibilityScope
import dev.kyralabs.pingogram.core.ui.transition.ProvideSharedTransitionScope
import dev.kyralabs.pingogram.feature.auth.navigation.authScreen
import dev.kyralabs.pingogram.feature.chat.ui.share.ShareInbox
import dev.kyralabs.pingogram.feature.chats.navigation.ChatListHeaderActions
import dev.kyralabs.pingogram.feature.chats.navigation.GlobalSearchState
import dev.kyralabs.pingogram.feature.chats.navigation.searchScreen
import dev.kyralabs.pingogram.feature.feedback.navigation.feedbackScreen
import dev.kyralabs.pingogram.feature.media.navigation.ReturnFromPictureInPictureEffect
import dev.kyralabs.pingogram.feature.media.navigation.navigateToMediaViewer
import dev.kyralabs.pingogram.feature.miniapp.navigation.miniAppScreen
import dev.kyralabs.pingogram.feature.miniapp.navigation.navigateToMiniApp
import dev.kyralabs.pingogram.ui.ProxyScreen
import dev.kyralabs.pingogram.widget.widgetChatPicker
import dev.kyralabs.pingogram.widget.widgetReply

/**
 * The app's single `NavHost`: the login flow ([AuthRoute]) and the signed-in app ([MainGraph]). [uiState] (signed in
 * or out, never loading) picks the graph: the start destination when the `NavHost` first appears, and a reset of the
 * back stack whenever the two disagree (`REQUIREMENTS.md` FR-A8).
 *
 * Transitions are the one page system (PageMotion.kt, stage 4.1b parameters): a pushed or full-screen
 * screen slides in full-width and opaque over the screen below, which parallaxes a quarter width away;
 * Back — button or predictive gesture, seeked by the gesture — slides it back out the same way as the
 * screen below returns. Tabs and the two
 * graphs switch in one opaque frame. There is no fade, scale or clip band in any page transition.
 *
 * The `NavHost` sits in the app shell's `SharedTransitionLayout`, whose scope comes through
 * `LocalSharedTransitionScope` (`PingogramApp`, [ProvideSharedTransitionScope]), and each destination that shares
 * content provides its own animated visibility scope ([ProvideNavAnimatedVisibilityScope]): the conversation and the
 * media viewer share their photos, videos and GIFs (the container transform of `sharedMediaBounds`, morphing between
 * the media's corners in its bubble and the viewer's), the Chats tab's "New chat" button grows into the New chat
 * screen (`containerTransform`), and the shell's search button into search ([search], full screen or docked in the
 * Chats tab's list pane).
 *
 * The media viewer's Forward opens the forward sheet, a dialog destination of `feature:chat`, above it, and the viewer
 * shows what came of it ([mediaViewer]). What another app shares opens the share sheet, another, above any screen
 * ([share]). A user's profile ([profile]) is pushed above the conversation whose title, a sender's avatar or name, or a
 * mention opened it, growing out of the title's avatar (`avatarTransform`), and so is a group's or channel's info page
 * ([chatInfo]); on extra-large windows the Chats tab opens both beside the conversation instead. On expanded and wider
 * windows, a chat that search, a deep link or a profile opens shows in the Chats tab's detail pane ([navigateToChat]).
 *
 * [chatToOpen], a chat a notification asked for, opens in the Chats tab's pane ([navigateToChat]) once the main graph
 * shows, and is reported to [onChatOpened]; signed out, it is dropped and reported too. While a chat that another
 * app asked for is on its way to the pane ([chatComing]), the Chats tab composed for it waits with its list.
 *
 * The QR code scanner (from the Contacts tab, the user's QR code, or Active sessions' "Link desktop device") is full
 * screen; a Telegram link it read closes it and opens through [onOpenLinkTarget], the app's link dispatcher, as a
 * tapped link would. An invitation's join sheet is a dialog destination like the forward sheet ([chatInvite]).
 */
@Composable
internal fun PingogramNavHost(
    navController: NavHostController,
    uiState: MainActivityUiState,
    search: GlobalSearchState,
    modifier: Modifier = Modifier,
    headerActions: ChatListHeaderActions? = null,
    chatToOpen: ChatToOpen? = null,
    onChatOpened: () -> Unit = {},
    pageToOpen: PageToOpen? = null,
    onPageOpened: () -> Unit = {},
    onOpenLinkTarget: (LinkTarget) -> Unit = {},
    shares: ShareInbox? = null,
    chatComing: () -> Boolean = { false },
) {
    // Saved with the back stack, so after rotation or process death the restored back stack finds the same graph.
    val startSignedIn = rememberSaveable { uiState == MainActivityUiState.SignedIn }
    // Read by the callbacks when they run, so the graph is not built again as the window changes.
    val besideList = rememberChatBesideList()
    NavHost(
        navController = navController,
        startDestination = if (startSignedIn) MainGraph else AuthRoute,
        modifier = modifier,
        enterTransition = { enter() },
        exitTransition = { exit() },
        popEnterTransition = { popEnter() },
        popExitTransition = { popExit() },
        // The predictive gesture seeks the same slide-out as the button
        // (原路返回, 跟手), full-screen pages included.
        predictivePopEnterTransition = { if (isTabSwitch()) EnterTransition.None else pagePopEnter() },
        predictivePopExitTransition = {
            if (isTabSwitch()) ExitTransition.None
            else if (isPop() || initialState.destination.isFullScreen()) pagePopExit()
            else ExitTransition.None
        },
    ) {
        // MainActivityUiState turns SignedIn on the same step, and the effect below leaves the flow then.
        // Navigating here as well could act on a login that a logout has already replaced.
        authScreen(onAuthorized = {})
        mainGraph(navController, search, besideList, onOpenLinkTarget, headerActions, shares, chatComing)
    }
    SessionNavigationEffect(navController, uiState)
    OpenChatEffect(navController, uiState, chatToOpen, onChatOpened)
    OpenPageEffect(navController, uiState, pageToOpen, onPageOpened)
    ReturnFromPictureInPictureEffect(navController)
}

/**
 * A destination comes in (PageMotion.kt): a pushed or full-screen screen slides in full-width and
 * opaque over the screen below on the push clock; a tab or a graph switches in one opaque frame, its
 * background and content together (the bottom-bar indicator carries that motion).
 */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.enter(): EnterTransition =
    when {
        targetState.destination.isFullScreen() && initialState.destination.isInMainGraph() -> pageEnter()
        isPush() -> pageEnter()
        else -> EnterTransition.None
    }

/** A destination is left for another: below a sliding page it stays exactly as it is until covered. */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.exit(): ExitTransition =
    when {
        targetState.destination.isFullScreen() && initialState.destination.isInMainGraph() -> pageExit()
        isPush() -> pageExit()
        else -> ExitTransition.None
    }

/**
 * Back to a destination: it returns from its parallax offset under the page sliding out (stage 4.1b).
 * Stage 4.7: except a tab switch — returning to the Chats tab is a back-stack pop (popUpTo the start
 * tab), so it took this slide while the outgoing tab's exit was None: the chats page slid in from its
 * parallax offset over the still-composed outgoing tab for the whole pop clock, and with transparent
 * page roots the old tab ghosted through (owner recording). Tabs switch in one opaque frame, both ways.
 */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.popEnter(): EnterTransition =
    if (isTabSwitch()) EnterTransition.None else pagePopEnter()

/** A destination is popped: it slides back out the way it came in, on the pop clock, no fade. */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.popExit(): ExitTransition =
    when {
        isTabSwitch() -> ExitTransition.None
        initialState.destination.isFullScreen() -> pagePopExit()
        isPop() -> pagePopExit()
        else -> ExitTransition.None
    }

/** Both sides are top-level tabs: an instant opaque switch, never a slide (stage 4.0, fixed stage 4.7). */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.isTabSwitch(): Boolean =
    initialState.destination.topLevelDestination() != null &&
        targetState.destination.topLevelDestination() != null

/** A screen is pushed above another of the signed-in app. */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.isPush(): Boolean =
    targetState.destination.isPushed() && initialState.destination.isInMainGraph()

/** A pushed screen goes back to another of the signed-in app. */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.isPop(): Boolean =
    initialState.destination.isPushed() && targetState.destination.isInMainGraph()

/**
 * A screen of the signed-in app pushed above a tab (the conversation, the archive, search, a settings page), as
 * opposed to a tab itself or a full-screen destination.
 */
private fun NavDestination.isPushed(): Boolean = isInMainGraph() && topLevelDestination() == null && !isFullScreen()

private fun NavGraphBuilder.mainGraph(
    navController: NavHostController,
    search: GlobalSearchState,
    besideList: State<Boolean>,
    onOpenLinkTarget: (LinkTarget) -> Unit,
    headerActions: ChatListHeaderActions?,
    shares: ShareInbox? = null,
    chatComing: () -> Boolean = { false },
) {
    navigation<MainGraph>(startDestination = TopLevelDestination.Start.route) {
        val openChat = { chatId: Long -> navController.navigate(ChatRoute(chatId)) { launchSingleTop = true } }
        // Full screen above everything, the list-detail layout too.
        val openMedia = { chatId: Long, messageId: Long -> navController.navigateToMediaViewer(chatId, messageId) }
        chatsTab(navController, search, headerActions, openChat, openMedia, chatComing)
        contacts(navController, openChat)
        // Stage 1: the Proxy tab placeholder (sing-box later, no function yet).
        composable<ProxyRoute> { ProxyScreen() }
        settings(navController)
        qrScanner(navController, onOpenLinkTarget)
        // A bot's Mini App, full screen above the screen it was opened from (docs/adr/0044-mini-apps.md).
        miniAppScreen(
            onClose = { navController.popBackStack() },
            onOpenLinkTarget = onOpenLinkTarget,
            onSwitchInline = { route, chatId -> navController.switchInline(route, chatId, shares) },
            onOpenPreparedMessage = { navController.navigate(it) },
        )
        // "Send feedback", from Settings → About (LocalFeedbackLauncher, provided by PingogramApp).
        feedbackScreen(onBack = { navController.popBackStack() })
        // Full-screen search, on compact and medium windows (expanded ones dock it in the Chats tab's list pane):
        // results push the conversation above it, as the archive does, and back returns to the results. In a window
        // that grew while it showed, they open beside the chat list.
        searchScreen(
            state = search,
            onBack = { navController.popBackStack() },
            onOpenChat = { chatId -> navController.navigateToChat(chatId, inPane = besideList.value) },
            onOpenMessage = { chatId, messageId ->
                navController.navigateToChat(chatId, messageId, inPane = besideList.value)
            },
            onOpenMiniApp = navController::navigateToMiniApp,
        )
        archive(navController, openChat)
        newChatScreens(navController)
        chatScreens(navController, openMedia)
        profile(navController, besideList)
        chatInfo(navController, besideList)
        pollStatistics(navController)
        chatInvite(navController)
        chatFolderInvite(navController)
        oauthLogin(navController)
        mediaViewer(navController)
        // The video feed (Stage 7.8), full screen above the Chats tab.
        videoFeed(navController)
        stories(navController, shares)
        share(navController)
        // A Conversation widget's "Choose a chat" (board 33), a sheet above whatever shows.
        widgetChatPicker(onClose = { navController.popBackStack<WidgetChatPickerRoute>(inclusive = true) })
        // A Conversation widget's Reply (board 33), its small reply sheet above whatever shows.
        widgetReply(onClose = { navController.popBackStack<WidgetReplyRoute>(inclusive = true) })
    }
}

/**
 * Moves the back stack into the graph [uiState] calls for whenever the state or the destination changes: the main
 * graph once logged in; a new login flow for any other step, whether the user logged out here or on another device,
 * the session was revoked, or TDLib started over after `Closed`. Both moves replace the whole back stack, so Back
 * never leads into the other graph.
 */
@Composable
private fun SessionNavigationEffect(
    navController: NavHostController,
    uiState: MainActivityUiState,
) {
    val currentEntry by navController.currentBackStackEntryAsState()
    val destination = currentEntry?.destination
    LaunchedEffect(uiState, destination) {
        // No destination yet: the NavHost has not set its graph.
        if (destination == null) return@LaunchedEffect
        when (uiState) {
            MainActivityUiState.SignedIn -> if (!destination.isInMainGraph()) navController.navigateToMainGraph()
            MainActivityUiState.SignedOut -> if (!destination.isAuth()) navController.navigateToAuthGraph()
            MainActivityUiState.Loading -> Unit
        }
    }
}

