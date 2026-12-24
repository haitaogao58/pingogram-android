package dev.kyralabs.pingogram.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import dev.kyralabs.pingogram.core.navigation.ChatRoute
import dev.kyralabs.pingogram.core.navigation.ForwardRoute
import dev.kyralabs.pingogram.core.navigation.MakeStickerRoute
import dev.kyralabs.pingogram.core.navigation.MediaViewerRoute
import dev.kyralabs.pingogram.core.navigation.TextStyleRoute
import dev.kyralabs.pingogram.core.navigation.VideoFeedRoute
import dev.kyralabs.pingogram.feature.chat.navigation.ForwardNotices
import dev.kyralabs.pingogram.feature.chat.navigation.forwardSheet
import dev.kyralabs.pingogram.feature.chat.navigation.textStyleSheet
import dev.kyralabs.pingogram.feature.media.navigation.makeStickerScreen
import dev.kyralabs.pingogram.feature.media.navigation.mediaViewerScreen
import dev.kyralabs.pingogram.feature.media.navigation.videoFeedScreen

/**
 * The media viewer, which closing removes from the back stack only while it is there, and the forward sheet its Forward
 * opens: a dialog above the viewer, which stays below it, and leaves once the sheet closed. After forwarding to one
 * chat, the viewer's snackbar opens that chat in the viewer's place, as the conversation's does: above the
 * conversation the viewer was opened from, so back returns there. "Make a sticker" opens the sticker maker (boards
 * 14a, 14b) in the viewer's place too, which closes back to that conversation.
 */
internal fun NavGraphBuilder.mediaViewer(navController: NavHostController) {
    mediaViewerScreen(
        // The viewer and nothing below it: a second close, e.g. a swipe while its exit plays, does nothing.
        onBack = { navController.popBackStack<MediaViewerRoute>(inclusive = true) },
        onShowInChat = { chatId, messageId -> navController.showMessageInChat(chatId, messageId) },
        onForward = { chatId, messageIds ->
            navController.navigate(ForwardRoute(chatId, messageIds)) { launchSingleTop = true }
        },
        onMakeSticker = { fileId ->
            navController.navigate(MakeStickerRoute(fileId)) { popUpTo<MediaViewerRoute> { inclusive = true } }
        },
        // Douyin-style rail avatar: a user's profile / a channel's or group's info, pushed above the
        // viewer (back returns to it), the same routes the chat title opens.
        onOpenProfile = navController::navigateToProfile,
        onOpenChatInfo = navController::navigateToChatInfo,
        notices = { snackbarHostState ->
            ForwardNotices(snackbarHostState) { chatId ->
                navController.navigate(ChatRoute(chatId)) { popUpTo<MediaViewerRoute> { inclusive = true } }
            }
        },
    )
    forwardSheet(onClose = { navController.popBackStack<ForwardRoute>(inclusive = true) })
    textStyleSheet(onClose = { navController.popBackStack<TextStyleRoute>(inclusive = true) })
    makeStickerScreen(onClose = { navController.popBackStack<MakeStickerRoute>(inclusive = true) })
}

/**
 * The video feed (Stage 7.8 刷视频), full screen above the Chats tab (it is in `FULL_SCREEN`, so no navigation
 * bar or rail shows over it). "Show in chat" pushes the conversation above the feed instead of replacing it
 * (unlike the viewer's [showMessageInChat], which pops the viewer first): back from the conversation returns to
 * the feed where it left off, and the feed's view model and player survive below. The conversation itself is not
 * full screen, so the navigation bar shows over it as usual, and hides again back on the feed. Forward opens the
 * same sheet as the viewer's, above the feed; after forwarding to one chat, the feed's snackbar opens that chat
 * above the feed, so back still returns here.
 */
internal fun NavGraphBuilder.videoFeed(navController: NavHostController) {
    videoFeedScreen(
        onBack = { navController.popBackStack<VideoFeedRoute>(inclusive = true) },
        onShowInChat = { chatId, messageId ->
            navController.navigate(ChatRoute(chatId, messageId)) { launchSingleTop = true }
        },
        onForward = { chatId, messageIds ->
            navController.navigate(ForwardRoute(chatId, messageIds)) { launchSingleTop = true }
        },
        onOpenProfile = navController::navigateToProfile,
        onOpenChatInfo = navController::navigateToChatInfo,
        notices = { snackbarHostState ->
            ForwardNotices(snackbarHostState) { chatId ->
                navController.navigate(ChatRoute(chatId)) { launchSingleTop = true }
            }
        },
    )
}
