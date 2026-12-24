package dev.kyralabs.pingogram.feature.chat.ui.pinned

import android.content.Context
import android.view.Surface
import androidx.annotation.StringRes
import dev.kyralabs.pingogram.core.common.ErrorToastGuard
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialAlertDialog as AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialTextButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kyralabs.pingogram.core.ui.file.ExternalFileResult
import dev.kyralabs.pingogram.core.ui.file.viewTdlibFile
import dev.kyralabs.pingogram.core.ui.text.errorMessage
import dev.kyralabs.pingogram.core.ui.text.isDebuggable
import dev.kyralabs.pingogram.core.ui.theme.WallpaperColorsTheme
import dev.kyralabs.pingogram.core.ui.theme.isDarkTheme
import dev.kyralabs.pingogram.core.ui.trace.MediaViewerTrace
import dev.kyralabs.pingogram.core.ui.wallpaper.PhotoSeedEffect
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.ChatEvent
import dev.kyralabs.pingogram.feature.chat.ui.DeleteMessagesAlert
import dev.kyralabs.pingogram.feature.chat.ui.FileNameDialog
import dev.kyralabs.pingogram.feature.chat.ui.OnDemand
import dev.kyralabs.pingogram.feature.chat.ui.PollEvent
import dev.kyralabs.pingogram.feature.chat.ui.content.LocalVideoNoteSurface
import dev.kyralabs.pingogram.feature.chat.ui.copiedNotice
import dev.kyralabs.pingogram.feature.chat.ui.copyPlainText
import dev.kyralabs.pingogram.feature.chat.ui.interactions.MessageInteractionsOnDemand
import dev.kyralabs.pingogram.feature.chat.ui.interactions.MessageInteractionsRequest
import dev.kyralabs.pingogram.feature.chat.ui.openMap
import dev.kyralabs.pingogram.feature.chat.ui.openedFileNotice
import dev.kyralabs.pingogram.feature.chat.ui.poll.PollVotersBottomSheet
import dev.kyralabs.pingogram.feature.chat.ui.poll.StopPollAlert
import dev.kyralabs.pingogram.feature.chat.ui.quizAnswered
import dev.kyralabs.pingogram.feature.chat.ui.rememberOnDemand
import dev.kyralabs.pingogram.feature.chat.ui.rememberUriOpener
import dev.kyralabs.pingogram.feature.chat.ui.replyNotice
import dev.kyralabs.pingogram.feature.chat.ui.wallpaper.ChatWallpaperViewModel
import dev.kyralabs.pingogram.feature.chat.ui.wallpaper.LocalConversationWallpaper
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The pinned messages page of the route's conversation (`docs/DESIGN_SYSTEM.md` §6 "Pinned messages bar"): hoists
 * [PinnedMessagesViewModel], asks before unpinning them all, and turns its effects into snackbars and copies; it goes
 * where [navigation] says: back to the conversation after a jump, which shows the message, the media viewer for a
 * tapped photo, video or GIF, and the profiles, chats and threads messages name. A location opens in a maps app; a
 * downloaded document in another app through [openFile], or a snackbar says that no app can. What plays pauses when
 * the page stops, and a round video message draws on the page's player. Polls show their voters' sheet, open their
 * links and answer a quiz with the conversation's haptic. All of it shows in chat [chatId]'s wallpaper and its colors,
 * as the conversation does ([PinnedPageWallpaper]). The conversation's message menu shows over the page, with its
 * questions before a pin is deleted or a poll stopped, and who saw or reacted to a pin ([PinnedMenuOverlays]).
 */
@Composable
internal fun PinnedMessagesRoute(
    chatId: Long,
    navigation: PinnedPageNavigation,
    modifier: Modifier = Modifier,
    viewModel: PinnedMessagesViewModel = hiltViewModel(),
    wallpaperViewModel: ChatWallpaperViewModel =
        hiltViewModel<ChatWallpaperViewModel, ChatWallpaperViewModel.Factory>(key = "wallpaper-$chatId") {
            it.create(chatId)
        },
    openFile: Context.(path: String, mimeType: String?, chooserTitle: String) -> ExternalFileResult =
        Context::viewTdlibFile,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val interactions = rememberOnDemand<MessageInteractionsRequest>()
    PinnedEffects(viewModel, snackbarHostState, navigation, openFile, interactions::send)
    // What plays pauses while another screen covers the page or the app is in the background.
    LifecycleStartEffect(viewModel) { onStopOrDispose { viewModel.onEvent(PinnedPageEvent.Stopped) } }
    val videoNoteSurface = remember(viewModel) { { surface: Surface? -> viewModel.videoNoteSurface = surface } }
    val votersSheet by viewModel.votersSheet.collectAsStateWithLifecycle()
    val actions by viewModel.messageActions.collectAsStateWithLifecycle()
    PinnedPageWallpaper(wallpaperViewModel) {
        CompositionLocalProvider(LocalVideoNoteSurface provides videoNoteSurface) {
            PinnedMessagesScreen(
                state = state,
                onEvent = viewModel::onEvent,
                onBack = navigation.onBack,
                modifier = modifier,
                transfers = viewModel.transfers,
                snackbarHostState = snackbarHostState,
                actions = actions,
            )
        }
        PinnedMenuOverlays(viewModel, interactions, "pinned-$chatId", navigation)
        votersSheet?.let { sheet ->
            PollVotersBottomSheet(sheet) { event ->
                if (event is PollEvent) viewModel.onEvent(PinnedPageEvent.Poll(event))
            }
        }
        if (state.confirmUnpinAll) {
            UnpinAllAlert(
                onConfirm = { viewModel.onEvent(PinnedPageEvent.ConfirmUnpinAll) },
                onDismiss = { viewModel.onEvent(PinnedPageEvent.DismissUnpinAll) },
            )
        }
    }
}

/**
 * [content] in the conversation's wallpaper ([ChatWallpaperViewModel]: the chat's own, else the account's) and in its
 * colors (`docs/adr/0041-chat-colors-from-the-wallpaper.md`), as `ChatRoute` shows the conversation; a photo's seed
 * color is found and kept the first time, as there.
 */
@Composable
private fun PinnedPageWallpaper(
    viewModel: ChatWallpaperViewModel,
    content: @Composable () -> Unit,
) {
    val wallpaper by viewModel.wallpaper.collectAsStateWithLifecycle()
    val shown = wallpaper.forTheme(isDarkTheme())
    PhotoSeedEffect(shown.wallpaper, seedKnown = shown.seed != null, viewModel::keepSeed)
    CompositionLocalProvider(LocalConversationWallpaper provides wallpaper) {
        WallpaperColorsTheme(shown.seed, content = content)
    }
}

/**
 * What the page's message menu shows over it: the question before a pin is deleted, the one before a poll is stopped,
 * and who saw or reacted to a pin ([interactions], its view model keyed by [key], made at the first request).
 */
@Composable
private fun PinnedMenuOverlays(
    viewModel: PinnedMessagesViewModel,
    interactions: OnDemand<MessageInteractionsRequest>,
    key: String,
    navigation: PinnedPageNavigation,
) {
    val deleteDialog by viewModel.deleteDialog.collectAsStateWithLifecycle()
    val stopPollDialog by viewModel.stopPollDialog.collectAsStateWithLifecycle()
    val onMenuEvent: (ChatEvent) -> Unit = { event -> viewModel.onEvent(PinnedPageEvent.Menu(event)) }
    deleteDialog?.let { dialog ->
        DeleteMessagesAlert(
            dialog = dialog,
            onConfirm = { onMenuEvent(ChatEvent.ConfirmDelete(it)) },
            onDismiss = { onMenuEvent(ChatEvent.DismissDelete) },
        )
    }
    if (stopPollDialog != null) {
        StopPollAlert { event -> if (event is PollEvent) viewModel.onEvent(PinnedPageEvent.Poll(event)) }
    }
    MessageInteractionsOnDemand(interactions, key, navigation.onOpenProfile, navigation.onOpenChat)
}

/**
 * Turns [viewModel]'s effects into what the page does: going where [navigation] says, another app through [openFile],
 * links, haptics, the clipboard, who saw or reacted to a pin ([onOpenInteractions]), and snackbars on
 * [snackbarHostState], the newest replacing the one shown.
 */
@Composable
private fun PinnedEffects(
    viewModel: PinnedMessagesViewModel,
    snackbarHostState: SnackbarHostState,
    navigation: PinnedPageNavigation,
    openFile: Context.(path: String, mimeType: String?, chooserTitle: String) -> ExternalFileResult,
    onOpenInteractions: (MessageInteractionsRequest) -> Unit,
) {
    val currentNavigation by rememberUpdatedState(navigation)
    val context = LocalContext.current
    val resources = LocalResources.current
    val haptics = LocalHapticFeedback.current
    val openUri = rememberUriOpener()
    val showDetails = isDebuggable()
    // Stage 7.7: the full-file-name dialog, held here so it outlives the menu that asked for it.
    var fileName by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(viewModel) {
        var snackbar: Job? = null
        viewModel.effects.collect { effect ->
            val message =
                when {
                    currentNavigation.follow(effect) -> {
                        ""
                    }

                    effect is PinnedPageEffect.OpenFile -> {
                        context.openedFileNotice(effect.open, resources, openFile)
                    }

                    effect is PinnedPageEffect.CopyText -> {
                        context.copyPlainText(effect.text)
                        copiedNotice(resources)
                    }

                    effect is PinnedPageEffect.ShowFileName -> {
                        fileName = effect.name
                        ""
                    }

                    // Edits, the only effects that pick a replacement, go to the conversation.
                    effect is PinnedPageEffect.Reply -> {
                        context.replyNotice(effect.effect, resources, Context::copyPlainText) { false }
                    }

                    effect is PinnedPageEffect.OpenInteractions -> {
                        onOpenInteractions(effect.request)
                        ""
                    }

                    effect is PinnedPageEffect.OpenUrl -> {
                        if (openUri(effect.url)) "" else resources.getString(UiR.string.sponsored_no_app)
                    }

                    effect is PinnedPageEffect.OpenLocation -> {
                        context.openMap(effect.open, resources)
                    }

                    effect is PinnedPageEffect.QuizAnswered -> {
                        haptics.quizAnswered(effect.correct)
                    }

                    effect is PinnedPageEffect.ShowError -> {
                        if (ErrorToastGuard.mayShow("user:pinned-page", effect.error)) {
                            errorMessage(resources, effect.error, showDetails)
                        } else {
                            ""
                        }
                    }

                    else -> {
                        effect.notice()?.let(resources::getString).orEmpty()
                    }
                }
            if (message.isNotEmpty()) {
                snackbar?.cancel()
                snackbar = launch { snackbarHostState.showSnackbar(message) }
            }
        }
    }
    fileName?.let { name ->
        FileNameDialog(
            name = name,
            onCopy = {
                context.copyPlainText(name)
                fileName = null
                val notice = copiedNotice(resources)
                if (notice.isNotEmpty()) scope.launch { snackbarHostState.showSnackbar(notice) }
            },
            onClose = { fileName = null },
        )
    }
}

/** Goes where [effect] says, if it says to go somewhere: whether it did. */
private fun PinnedPageNavigation.follow(effect: PinnedPageEffect): Boolean {
    when (effect) {
        PinnedPageEffect.Leave -> {
            onBack()
        }

        is PinnedPageEffect.OpenMedia -> {
            // The viewer ends the section once it has drawn the media's page (docs/PERFORMANCE.md §9).
            MediaViewerTrace.beginOpen()
            onOpenMedia(effect.chatId, effect.messageId)
        }

        is PinnedPageEffect.OpenProfile -> {
            onOpenProfile(effect.userId)
        }

        is PinnedPageEffect.OpenChat -> {
            onOpenChat(effect.chatId)
        }

        is PinnedPageEffect.OpenMessage -> {
            onOpenMessage(effect.chatId, effect.messageId)
        }

        is PinnedPageEffect.OpenThread -> {
            onOpenThread(effect.chatId, effect.topic)
        }

        else -> {
            return false
        }
    }
    return true
}

/** The snackbar of an effect that only says something; null for the others. */
@StringRes
private fun PinnedPageEffect.notice(): Int? =
    when (this) {
        PinnedPageEffect.ForwardSourceHidden -> R.string.chat_forward_source_hidden
        PinnedPageEffect.ActionUnavailable -> R.string.message_action_unavailable
        PinnedPageEffect.PlaybackFailed -> R.string.content_playback_failed
        PinnedPageEffect.UnpinnedAll -> R.string.pinned_unpinned_all
        else -> null
    }

/** The destructive question before every message of the conversation is unpinned for everyone. */
@Composable
private fun UnpinAllAlert(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(UiR.drawable.ic_keep_off), contentDescription = null) },
        title = { Text(stringResource(R.string.pinned_unpin_all_title)) },
        text = { Text(stringResource(R.string.pinned_unpin_all_body)) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text(stringResource(R.string.pinned_unpin_all_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.pinned_unpin_all_cancel))
            }
        }, containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f))
}
