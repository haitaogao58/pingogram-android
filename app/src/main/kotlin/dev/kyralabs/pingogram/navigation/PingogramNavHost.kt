package dev.kyralabs.pingogram.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.FloatingWindow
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
import dev.kyralabs.pingogram.core.navigation.ArchiveRoute
import dev.kyralabs.pingogram.core.navigation.AuthRoute
import dev.kyralabs.pingogram.core.navigation.ChatRoute
import dev.kyralabs.pingogram.core.navigation.ChatsRoute
import dev.kyralabs.pingogram.core.navigation.MainGraph
import dev.kyralabs.pingogram.core.navigation.NewChatRoute
import dev.kyralabs.pingogram.core.navigation.ProxiesRoute
import dev.kyralabs.pingogram.core.navigation.ProxyRoute
import dev.kyralabs.pingogram.core.navigation.WidgetChatPickerRoute
import dev.kyralabs.pingogram.core.navigation.WidgetReplyRoute
import dev.kyralabs.pingogram.core.ui.theme.PageMotion
import dev.kyralabs.pingogram.core.ui.theme.PageTransitionBarrier
import dev.kyralabs.pingogram.core.ui.theme.centerExpandEnter
import dev.kyralabs.pingogram.core.ui.theme.centerExpandExit
import dev.kyralabs.pingogram.core.ui.theme.predictiveBackPopEnter
import dev.kyralabs.pingogram.core.ui.theme.predictiveCenterFoldExit
import dev.kyralabs.pingogram.core.ui.theme.predictiveFullScreenExit
import dev.kyralabs.pingogram.core.ui.theme.rememberPageTransitioning
import dev.kyralabs.pingogram.core.ui.transition.ProvideNavAnimatedVisibilityScope
import dev.kyralabs.pingogram.core.ui.transition.ProvideSharedTransitionScope
import dev.kyralabs.pingogram.feature.auth.navigation.authScreen
import dev.kyralabs.pingogram.feature.chat.navigation.navigateToScheduledMessages
import dev.kyralabs.pingogram.feature.chat.ui.share.ShareInbox
import dev.kyralabs.pingogram.feature.chats.navigation.ChatListHeaderActions
import dev.kyralabs.pingogram.feature.chats.navigation.GlobalSearchState
import dev.kyralabs.pingogram.feature.chats.navigation.searchScreen
import dev.kyralabs.pingogram.feature.contacts.navigation.navigateToEditContact
import dev.kyralabs.pingogram.feature.contacts.navigation.navigateToNewContact
import dev.kyralabs.pingogram.feature.feedback.navigation.feedbackScreen
import dev.kyralabs.pingogram.feature.media.navigation.ReturnFromPictureInPictureEffect
import dev.kyralabs.pingogram.feature.media.navigation.navigateToMediaViewer
import dev.kyralabs.pingogram.feature.media.navigation.navigateToNewStory
import dev.kyralabs.pingogram.feature.media.navigation.navigateToStoryViewer
import dev.kyralabs.pingogram.feature.miniapp.navigation.miniAppScreen
import dev.kyralabs.pingogram.feature.miniapp.navigation.navigateToMiniApp
import dev.kyralabs.pingogram.ui.ChatsListDetail
import dev.kyralabs.pingogram.ui.ProxyScreen
import dev.kyralabs.pingogram.widget.widgetChatPicker
import dev.kyralabs.pingogram.widget.widgetReply

/**
 * The app's single `NavHost`: the login flow ([AuthRoute]) and the signed-in app ([MainGraph]). [uiState] (signed in
 * or out, never loading) picks the graph: the start destination when the `NavHost` first appears, and a reset of the
 * back stack whenever the two disagree (`REQUIREMENTS.md` FR-A8).
 *
 * Transitions follow `docs/DESIGN_SYSTEM.md` §5, built from the theme's expressive motion scheme:
 * - **Pushed screens** ([isPushed]: the conversation, the archive, search, settings pages) unfold from the centre
 *   of the window up and down until they fill it ([centerExpandEnter], stage 3.3 owner direction) and fold back
 *   into the centre on Back ([centerExpandExit]); the screen below stays put and only fades.
 * - **Tabs** switch in one opaque frame; the floating bar's indicator carries the motion.
 * - **Full-screen destinations** ([isFullScreen]: the stories viewer, the QR code scanner) fade in and out on the
 *   page clock ([PageMotion]) over the screen below, which stays as it is meanwhile.
 * While a page moves, both pages' sheets paint an opaque backing (no ghost through translucent
 * glass) and a touch barrier covers them, so neither can be tapped mid-move.
 * - **The media viewer** is an overlay destination (`core:ui`'s `OverlayNavigator`, drawn by the shell's
 *   `OverlayHost`): the screen below stays composed under it, so a photo grows out of its bubble and shrinks back
 *   into it while nothing below composes anew.
 *
 * A predictive back gesture folds a pushed screen's centre band with the finger,原路逆向; a full-screen one
 * fades and shrinks on the same linear clock ([predictiveFullScreenExit]); the viewers follow the gesture
 * themselves. Each move runs a transition session (see `PageTransitionSession`): the floating bar, the
 * sheets' backing and the touch barrier all read its one progress.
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
    val motionScheme = MaterialTheme.motionScheme
    // Saved with the back stack, so after rotation or process death the restored back stack finds the same graph.
    val startSignedIn = rememberSaveable { uiState == MainActivityUiState.SignedIn }
    // Read by the callbacks when they run, so the graph is not built again as the window changes.
    val besideList = rememberChatBesideList()
    // Runs each page move's transition session: the sheets' opaque backing, the touch
    // barrier over both composed pages and the floating bar's slide all read its one
    // progress. Tab switches are instant and run nothing; dialog and overlay
    // destinations (FloatingWindow) are not page moves and must not slide the bar
    // away under a sheet or hold the barrier over the page below them.
    val transitioning = rememberPageTransitioning(navController, drivesBar = true) { destination ->
        destination != null && destination !is FloatingWindow &&
            (destination.isPushed() || destination.isFullScreen())
    }
    Box(modifier) {
        NavHost(
            navController = navController,
            startDestination = if (startSignedIn) MainGraph else AuthRoute,
            modifier = Modifier.fillMaxSize(),
            enterTransition = { enter(motionScheme) },
            exitTransition = { exit(motionScheme) },
            popEnterTransition = { popEnter(motionScheme) },
            popExitTransition = { popExit(motionScheme) },
            predictivePopEnterTransition = { predictiveBackPopEnter() },
            // Full-screen pages too (the QR code scanner, New story's picking): the gesture
            // fades and shrinks them on the button's linear clock, seeked by the finger.
            predictivePopExitTransition = {
                // Stage 3.8: a pushed page's predictive back seeks the same
                // centre fold as the button (原路返回, 跟手), not a separate
                // scale+fade on another clock — that mismatch read as 割裂.
                if (isPop()) predictiveCenterFoldExit(motionScheme) else predictiveFullScreenExit()
            },
        ) {
            // MainActivityUiState turns SignedIn on the same step, and the effect below leaves the flow then.
            // Navigating here as well could act on a login that a logout has already replaced.
            authScreen(onAuthorized = {})
            mainGraph(navController, search, besideList, onOpenLinkTarget, headerActions, shares, chatComing)
        }
        PageTransitionBarrier(active = transitioning)
    }
    SessionNavigationEffect(navController, uiState)
    OpenChatEffect(navController, uiState, chatToOpen, onChatOpened)
    OpenPageEffect(navController, uiState, pageToOpen, onPageOpened)
    ReturnFromPictureInPictureEffect(navController)
}

/**
 * A destination comes in: a full-screen one fades in over the screen below, a pushed one slides in on the shared axis
 * ([axisDistance] pixels), any other fades through.
 */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.enter(
    motionScheme: MotionScheme,
): EnterTransition =
    when {
        targetState.destination.isFullScreen() -> fadeIn(PageMotion.enterSpec())
        // Stage 3.8: avatar-origin expand reverted (owner: 割裂); every
        // pushed page unfolds from the centre, one linear band.
        isPush() -> centerExpandEnter(motionScheme)
        // Stage 3.7 (owner recording, 代理↔设置): fade-through faded the
        // incoming tab in translucent over the outgoing one — content
        // first, its sheet/background solidifying after, both pages
        // ghosting. Tabs switch opaque in one frame, background and
        // content together; the bottom-bar indicator carries the motion.
        else -> EnterTransition.None
    }

/**
 * A destination is left for another: below a full-screen one it stays as it is meanwhile, until the `NavHost`'s
 * transition ends (the scope's `KeepUntilTransitionsFinished`); below a pushed one it slides away on the shared axis.
 */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.exit(
    motionScheme: MotionScheme,
): ExitTransition =
    when {
        targetState.destination.isFullScreen() -> ExitTransition.KeepUntilTransitionsFinished
        // Below a pushed screen unfolding over it: stays opaque and put
        // until covered (stage 3.3: fading it under a translucent entering
        // screen ghosted both and dipped to blank aurora mid-transition).
        isPush() -> ExitTransition.KeepUntilTransitionsFinished
        // Tabs switch in one opaque frame (above): nothing to keep.
        else -> ExitTransition.None
    }

/**
 * Back to a destination: from a full-screen one it is there at once, below it; from a pushed one it slides back on the
 * shared axis.
 */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.popEnter(
    motionScheme: MotionScheme,
): EnterTransition =
    when {
        initialState.destination.isFullScreen() -> EnterTransition.None
        // Back: the screen below is simply there, opaque, under the folding
        // band — no fade-in blank/ghost interval (stage 3.3).
        isPop() -> EnterTransition.None
        else -> EnterTransition.None
    }

/** A destination is popped: a full-screen one fades out over the screen below, a pushed one slides back. */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.popExit(
    motionScheme: MotionScheme,
): ExitTransition =
    when {
        initialState.destination.isFullScreen() -> fadeOut(PageMotion.exitSpec())
        // Back: folds back into the centre band it unfolded from.
        isPop() -> centerExpandExit(motionScheme)
        else -> ExitTransition.None
    }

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
        // The Proxy tab: sing-box placeholder plus a jump to the existing
        // Telegram proxy settings (ProxiesRoute, registered by settings()).
        composable<ProxyRoute> {
            ProxyScreen(
                onOpenProxies = { navController.navigate(ProxiesRoute) { launchSingleTop = true } },
            )
        }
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

