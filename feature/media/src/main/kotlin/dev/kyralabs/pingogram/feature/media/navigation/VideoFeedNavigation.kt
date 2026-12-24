package dev.kyralabs.pingogram.feature.media.navigation

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import dev.kyralabs.pingogram.core.navigation.VideoFeedRoute
import dev.kyralabs.pingogram.core.ui.transition.ProvideNavAnimatedVisibilityScope
import dev.kyralabs.pingogram.feature.media.ui.feed.VideoFeedRoute as VideoFeed

/**
 * Adds the video feed, [VideoFeedRoute] （刷视频， Stage 7.8), to the graph as an ordinary pushed destination
 * (not an overlay like the media viewer): the NavHost's page transitions slide it in full screen, and the
 * destination below it leaves composition while it shows. [onBack] leaves it, [onShowInChat] pushes the
 * conversation of the shown video's chat at its message above it (back returns to the feed), [onForward] opens
 * the forward sheet above it, the rail's avatar opens a profile or chat info above it, and [notices] shows, in
 * the feed's snackbar host, what came of forwarding.
 */
fun NavGraphBuilder.videoFeedScreen(
    onBack: () -> Unit,
    onShowInChat: (chatId: Long, messageId: Long) -> Unit,
    onForward: (chatId: Long, messageIds: List<Long>) -> Unit = { _, _ -> },
    onOpenProfile: ((userId: Long) -> Unit)? = null,
    onOpenChatInfo: ((chatId: Long) -> Unit)? = null,
    notices: @Composable (SnackbarHostState) -> Unit = {},
) {
    composable<VideoFeedRoute> {
        ProvideNavAnimatedVisibilityScope(this) {
            VideoFeed(
                onBack = onBack,
                onShowInChat = onShowInChat,
                onForward = onForward,
                onOpenProfile = onOpenProfile,
                onOpenChatInfo = onOpenChatInfo,
                notices = notices,
            )
        }
    }
}

/** Opens the video feed; once, however often it is tapped. */
fun NavController.navigateToVideoFeed() {
    navigate(VideoFeedRoute) { launchSingleTop = true }
}
