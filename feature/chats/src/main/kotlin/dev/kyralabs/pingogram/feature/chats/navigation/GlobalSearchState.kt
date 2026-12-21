package dev.kyralabs.pingogram.feature.chats.navigation

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.rememberViewModelStoreOwner
import dev.kyralabs.pingogram.core.navigation.MiniAppRoute
import dev.kyralabs.pingogram.core.ui.transition.FullBleedShape
import dev.kyralabs.pingogram.feature.chats.ui.SearchRoute

/**
 * Where global search shows and what it shares with the app's search button (`docs/DESIGN_SYSTEM.md` §5, §6 "Global
 * search"), held by the app shell across its navigation and the `NavHost`. The search button is the Chats tab's
 * header's ([ChatListHeaderActions]).
 *
 * - **Docked** ([isDocked]): on expanded windows search opens in the Chats tab's list pane ([SearchPane]) instead of as
 *   its own destination ([searchScreen]); the app shows the pane while this is true, and the pane sets it false when it
 *   closes. Saved, so docked search survives rotation and process death.
 * Search comes and goes on the centre band like every pushed page; the button does not morph
 * into it (the container transform was retired for ghosting and blank frames). The button only
 * stays away while search is composed ([searchesComposed]).
 */
@Stable
class GlobalSearchState(
    initiallyDocked: Boolean = false,
) {
    /** Search shows docked in the Chats tab's list pane. */
    var isDocked by mutableStateOf(initiallyDocked)

    /**
     * How many of search's sides are composed: one while search shows, and while it leaves. The
     * search button stays away until the count reaches zero, so it never shows over the
     * folding page.
     */
    internal var searchesComposed by mutableIntStateOf(0)

    companion object {
        /** Keeps whether search is docked across rotation and process death. */
        val Saver: Saver<GlobalSearchState, Boolean> =
            Saver(save = { it.isDocked }, restore = { GlobalSearchState(initiallyDocked = it) })
    }
}

/** A [GlobalSearchState], saved. */
@Composable
fun rememberGlobalSearchState(): GlobalSearchState =
    rememberSaveable(saver = GlobalSearchState.Saver) {
        GlobalSearchState()
    }

/**
 * The search button while search exists: no transform (see [GlobalSearchState]), the button
 * simply stays away through [GlobalSearchState.searchesComposed]. Kept as the call sites'
 * one place to say so; [shape] is the button's own corners, unused by any morph now.
 */
@Composable
fun Modifier.searchButtonTransform(
    state: GlobalSearchState,
    shape: CornerBasedShape,
): Modifier = this

/** Search's side: counts itself composed so the button stays away until it has left. */
@Composable
internal fun Modifier.searchTransform(
    state: GlobalSearchState,
    shape: CornerBasedShape,
): Modifier {
    DisposableEffect(state) {
        state.searchesComposed++
        onDispose { state.searchesComposed-- }
    }
    return this
}

/**
 * Global search docked in the Chats tab's list pane on expanded windows (`docs/DESIGN_SYSTEM.md` §6 "Global search",
 * §7): the same screen as the full-screen destination, in the pane's container ([shape], its rounded corners beside
 * the detail pane), growing out of the search button where the caller provides an animated visibility scope. A chat it
 * found calls [onOpenChat], a message [onOpenMessage]; the app opens them in the detail pane. An app's "Open" calls
 * [onOpenMiniApp].
 *
 * Its back arrow closes it ([GlobalSearchState.isDocked] false); system back is its caller's, which shows what is below
 * search with the back gesture's progress (`core:ui`'s `rememberSeekableSteps`). Its view model lives as long as the
 * pane ([rememberViewModelStoreOwner]): closed and opened again, search starts afresh, as the destination does.
 */
@Composable
fun SearchPane(
    state: GlobalSearchState,
    onOpenChat: (chatId: Long) -> Unit,
    onOpenMessage: (chatId: Long, messageId: Long) -> Unit,
    modifier: Modifier = Modifier,
    shape: CornerBasedShape = FullBleedShape,
    onOpenMiniApp: ((MiniAppRoute) -> Unit)? = null,
) {
    val close = { state.isDocked = false }
    CompositionLocalProvider(LocalViewModelStoreOwner provides rememberViewModelStoreOwner()) {
        SearchRoute(
            onBack = close,
            onOpenChat = onOpenChat,
            onOpenMessage = onOpenMessage,
            modifier = modifier.searchTransform(state, shape),
            onOpenMiniApp = onOpenMiniApp,
        )
    }
}
