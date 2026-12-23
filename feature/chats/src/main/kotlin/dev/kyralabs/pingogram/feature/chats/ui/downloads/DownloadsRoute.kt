package dev.kyralabs.pingogram.feature.chats.ui.downloads

import android.content.Context
import android.content.res.Resources
import android.text.format.Formatter
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kyralabs.pingogram.core.common.ErrorToastGuard
import dev.kyralabs.pingogram.core.ui.text.errorMessage
import dev.kyralabs.pingogram.core.ui.text.isDebuggable
import dev.kyralabs.pingogram.feature.chats.R
import kotlinx.coroutines.launch

/**
 * The Downloads page (`REQUIREMENTS.md` "Downloads"), pushed above the screen that opens it: hoists its
 * [DownloadsViewModel]; a row shows its file's message through [onOpenMessage], the "Automatic download" row opens
 * Data and storage through [onOpenAutomaticDownload], removals and refusals are snackbars, and [onBack] leaves.
 */
@Composable
internal fun DownloadsRoute(
    onBack: () -> Unit,
    onOpenMessage: (chatId: Long, messageId: Long) -> Unit,
    onOpenAutomaticDownload: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DownloadsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnOpenMessage by rememberUpdatedState(onOpenMessage)
    val currentOnOpenAutomaticDownload by rememberUpdatedState(onOpenAutomaticDownload)
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val resources = LocalResources.current
    val showErrorDetails = isDebuggable()
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is DownloadsEffect.OpenMessage -> {
                    currentOnOpenMessage(effect.chatId, effect.messageId)
                }

                DownloadsEffect.OpenAutomaticDownload -> {
                    currentOnOpenAutomaticDownload()
                }

                is DownloadsEffect.Removed -> {
                    launch { snackbarHostState.showSnackbar(effect.message(resources, context)) }
                }

                is DownloadsEffect.Failed -> {
                    if (ErrorToastGuard.mayShow("user:downloads", effect.error)) {
                        val message = errorMessage(resources, effect.error, showErrorDetails)
                        launch { snackbarHostState.showSnackbar(message) }
                    }
                }
            }
        }
    }
    DownloadsScreen(state, viewModel::onEvent, onBack, modifier, snackbarHostState)
}

/** "12.4 MB freed" where the files were deleted from the phone, else "3 files removed". */
private fun DownloadsEffect.Removed.message(
    resources: Resources,
    context: Context,
): String =
    freedBytes?.let { resources.getString(R.string.downloads_freed, Formatter.formatShortFileSize(context, it)) }
        ?: resources.getQuantityString(R.plurals.downloads_removed, count, count)
