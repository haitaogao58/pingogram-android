package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalResources
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kyralabs.pingogram.core.common.ErrorToastGuard
import dev.kyralabs.pingogram.core.navigation.MiniAppRoute
import dev.kyralabs.pingogram.core.ui.component.rememberMiniAppRefusalSnackbar
import dev.kyralabs.pingogram.core.ui.text.errorMessage
import dev.kyralabs.pingogram.core.ui.text.isDebuggable
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Global search, pushed above the tabs: hoists its [SearchViewModel] and the search field's text (saved, so the query
 * survives rotation and process death, as the view model's copy does), and focuses the field once, on entry, which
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
    // Stage 4.0: focus (and the keyboard) only once the page has landed.
    // Focusing on the first frame raised the keyboard through the enter
    // transition while the ime insets relaid out the results every frame —
    // the keyboard misalignment the owner recorded. On the way out, clear
    // focus and hide the keyboard as the exit starts (button, system back
    // and predictive gesture all pass through PostExit), without waiting
    // for the keyboard animation before the page moves.
    val enterSettled = dev.kyralabs.pingogram.core.ui.transition.rememberEnterSettled()
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    LaunchedEffect(focusRequester, enterSettled) {
        if (enterSettled && !focusedOnEntry) {
            focusRequester.requestFocus()
            focusedOnEntry = true
        }
    }
    val navScope = dev.kyralabs.pingogram.core.ui.transition.LocalNavAnimatedVisibilityScope.current
    LaunchedEffect(navScope, keyboard, focusManager) {
        val transition = navScope?.transition ?: return@LaunchedEffect
        snapshotFlow { transition.targetState }
            .collect { target ->
                if (target == androidx.compose.animation.EnterExitState.PostExit) {
                    focusManager.clearFocus(force = true)
                    keyboard?.hide()
                }
            }
    }
    val leaveSearch = {
        focusManager.clearFocus(force = true)
        keyboard?.hide()
        onBack()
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
                    if (!ErrorToastGuard.mayShow("user:search-recents", effect.error)) return@collect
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
        onBack = leaveSearch,
        modifier = modifier,
        focusRequester = focusRequester,
        snackbarHostState = snackbarHostState,
    )
}
