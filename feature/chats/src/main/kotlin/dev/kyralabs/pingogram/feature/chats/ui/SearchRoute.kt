package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.animation.EnterExitState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kyralabs.pingogram.core.navigation.MiniAppRoute
import dev.kyralabs.pingogram.core.ui.component.rememberMiniAppRefusalSnackbar
import dev.kyralabs.pingogram.core.ui.text.errorMessage
import dev.kyralabs.pingogram.core.ui.text.isDebuggable
import dev.kyralabs.pingogram.core.ui.theme.PageMotion
import dev.kyralabs.pingogram.core.ui.theme.PageTransition
import dev.kyralabs.pingogram.core.ui.transition.LocalNavAnimatedVisibilityScope
import dev.kyralabs.pingogram.core.ui.transition.isReducedMotion
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Global search, pushed above the tabs: hoists its [SearchViewModel] and the search field's text (saved, so the query
 * survives rotation and process death, as the view model's copy does), and focuses the field once the page has unfolded, which
 * opens the keyboard; back from a conversation it opened, the keyboard stays closed. A chat result calls
 * [onOpenChat], a message result [onOpenMessage], an app's "Open" [onOpenMiniApp] where its Mini App may open (else a
 * snackbar says why not); [onBack] leaves.
 */
@Composable
internal fun SearchRoute(
    onBack: () -> Unit,
    onOpenChat: (chatId: Long) -> Unit,
    onOpenMessage: (chatId: Long, messageId: Long) -> Unit,
    modifier: Modifier = Modifier,
    onOpenMiniApp: ((MiniAppRoute) -> Unit)? = null,
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val textFieldState = rememberTextFieldState()
    val focusRequester = remember { FocusRequester() }
    var focusedOnEntry by rememberSaveable { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val reducedMotion = isReducedMotion()
    // The keyboard is a second clock: it waits until the centre band has unfolded, so
    // the IME animation never competes with the page move or drifts its centre. Backing
    // out during the wait cancels the request with the composition.
    LaunchedEffect(focusRequester) {
        if (!focusedOnEntry) {
            if (!reducedMotion) delay(PageMotion.ENTER_MS.toLong())
            focusRequester.requestFocus()
            focusedOnEntry = true
        }
    }
    // Hold the sheets' opaque backing for search's own move (docked search has no
    // NavHost move for the shell to follow; pushed search is counted twice, harmlessly).
    val transition = LocalNavAnimatedVisibilityScope.current?.transition
    LaunchedEffect(transition) {
        if (transition == null) return@LaunchedEffect
        snapshotFlow { transition.targetState }.collectLatest { target ->
            if (target == EnterExitState.Visible) {
                PageTransition.begin()
                try {
                    delay(PageMotion.ENTER_MS.toLong())
                } finally {
                    PageTransition.end()
                }
            } else if (target == EnterExitState.PostExit) {
                PageTransition.begin()
                try {
                    delay(PageMotion.EXIT_MS.toLong())
                } finally {
                    PageTransition.end()
                }
            }
        }
    }
    // Leaving by any route — arrow, button, gesture — focus and keyboard go with the
    // page, never lingering over the list it returns to.
    DisposableEffect(Unit) {
        onDispose {
            focusManager.clearFocus(force = true)
            keyboard?.hide()
        }
    }
    val leave = remember(focusManager, keyboard, onBack) {
        {
            focusManager.clearFocus(force = true)
            keyboard?.hide()
            onBack()
        }
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val showErrorDetails = isDebuggable()
    val currentOnOpenChat by rememberUpdatedState(onOpenChat)
    val currentOnOpenMessage by rememberUpdatedState(onOpenMessage)
    val currentOnOpenMiniApp by rememberUpdatedState(onOpenMiniApp)
    val showRefusal = rememberMiniAppRefusalSnackbar(snackbarHostState)
    LaunchedEffect(viewModel) {
        var snackbar: Job? = null
        viewModel.effects.collect { effect ->
            when (effect) {
                is SearchEffect.OpenChat -> {
                    currentOnOpenChat(effect.chatId)
                }

                is SearchEffect.OpenMessage -> {
                    currentOnOpenMessage(effect.chatId, effect.messageId)
                }

                is SearchEffect.OpenMiniApp -> {
                    currentOnOpenMiniApp?.invoke(effect.route)
                }

                is SearchEffect.MiniAppRefused -> {
                    snackbar?.cancel()
                    snackbar = launch { showRefusal(effect.refusal) }
                }

                is SearchEffect.ShowError -> {
                    val message = errorMessage(resources, effect.error, showErrorDetails)
                    // Cancelling showSnackbar dismisses its snackbar.
                    snackbar?.cancel()
                    if (message.isNotEmpty()) snackbar = launch { snackbarHostState.showSnackbar(message) }
                }
            }
        }
    }
    SearchScreen(
        state = state,
        textFieldState = textFieldState,
        onEvent = viewModel::onEvent,
        onBack = leave,
        modifier = modifier,
        focusRequester = focusRequester,
        snackbarHostState = snackbarHostState,
    )
}
