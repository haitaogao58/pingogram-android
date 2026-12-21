package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Velocity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.kyralabs.pingogram.core.ui.navigation.Covered
import dev.kyralabs.pingogram.core.ui.transition.LocalAnimationsPaused
import dev.kyralabs.pingogram.core.ui.transition.LocalCoverEntering
import dev.kyralabs.pingogram.core.ui.transition.LocalSurfacePlayback
import dev.kyralabs.pingogram.core.ui.transition.SurfacePlayback
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * [CoveringPanes]' cover, with what ends its way out. In the frame that ends it, its lifecycle stops at CREATED, so
 * what must end at once ends as its disposal ended it (what plays, a recording), and its focus goes. From then on it
 * is neither measured nor placed, so nothing draws, touches or reads it out, until [tearDownOnceStill] disposes of it;
 * view models it holds are cleared only then. Its endless animations hold still ([LocalAnimationsPaused]) from Back by
 * the button, and after a back gesture once it has left ([CoveringPanesState.holdsCover]). What plays on surfaces of
 * its own holds from Back and gives them up the frame after it has left ([SurfacePlayback]). While it comes in, it
 * says so ([LocalCoverEntering]).
 */
@Composable
internal fun CoverLayer(
    state: CoveringPanesState,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val parent = LocalLifecycleOwner.current
    val owner = remember(parent) { CappedLifecycleOwner(parent) }
    DisposableEffect(owner) {
        owner.attach()
        onDispose { owner.detach() }
    }
    val focusManager = LocalFocusManager.current
    val focus = remember { HeldFocus() }
    val left = state.hasLeft
    if (left) {
        DisposableEffect(owner) {
            if (focus.has) focusManager.clearFocus(force = true)
            owner.cap = Lifecycle.State.CREATED
            onDispose {}
        }
    }
    val outer = LocalAnimationsPaused.current
    val paused = remember(state, outer) { { state.holdsCover || outer() } }
    // Released in the frame after the one it left in, which does enough already, and before its teardown, which waits
    // two frames after it at least ([tearDownOnceStill]): the frame of its own where what plays gives its surface up.
    val released = remember { mutableStateOf(false) }
    if (left) LaunchedEffect(Unit) { withFrameNanos { released.value = true } }
    val entering = remember(state) { { state.isEntering } }
    val outerPlayback = LocalSurfacePlayback.current
    val playback =
        remember(state, outerPlayback) {
            {
                when {
                    state.isCovering -> outerPlayback()
                    released.value -> SurfacePlayback.Release
                    else -> SurfacePlayback.Hold
                }
            }
        }
    // Stage 3.3 (owner bug): from the first frame of the way out the cover
    // takes no touches — its content sits in a zero-size inner layout (still
    // drawn, clipped by the cover layer's centre band) so the list below is
    // scrollable at once instead of after the exit spring settles, the same
    // trick OverlayNavigator's GoingOut uses. Semantics and focus leave with
    // it ([Covered]).
    val goingOut = !state.isCovering && !left
    Box(
        modifier
            .layout { measurable, constraints ->
                if (state.hasLeft) {
                    layout(0, 0) {}
                } else {
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                }
            }.onFocusChanged { focus.has = it.hasFocus }
            .then(if (left || goingOut) Covered else Modifier),
    ) {
        Box(
            Modifier.layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                if (goingOut) {
                    layout(0, 0) { placeable.place(0, 0) }
                } else {
                    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                }
            },
        ) {
            CompositionLocalProvider(
                LocalLifecycleOwner provides owner,
                LocalAnimationsPaused provides paused,
                LocalSurfacePlayback provides playback,
                LocalCoverEntering provides entering,
                content = content,
            )
        }
    }
}

/**
 * Disposes of a cover that has left ([CoveringPanesState.hasLeft]) once [stillness] says nothing below has moved or
 * been about to for two frames, never in the frame that ended its way out: a fling reports its start a moment after
 * its finger lifts. After [COVER_TEARDOWN_TIMEOUT_MILLIS] it is disposed of anyway, so a long scroll never keeps it.
 */
internal suspend fun tearDownOnceStill(
    state: CoveringPanesState,
    stillness: Stillness,
) {
    snapshotFlow { state.hasLeft }.collectLatest { left ->
        if (!left) return@collectLatest
        withTimeoutOrNull(COVER_TEARDOWN_TIMEOUT_MILLIS) {
            do {
                snapshotFlow { stillness.isStill }.first { it }
                withFrameNanos { }
                withFrameNanos { }
            } while (!stillness.isStill)
        }
        state.tearDown()
    }
}

/**
 * Whether the layer below of [CoveringPanes] is still: no finger on the panes ([watchTouches]), and no scroll or fling
 * of its own (as the [NestedScrollConnection] of the layer below). A touch stops a fling, which then never reports its
 * end, so a new touch clears it.
 */
@Stable
internal class Stillness : NestedScrollConnection {
    private var touched by mutableStateOf(false)
    private var dragging by mutableStateOf(false)
    private var flinging by mutableStateOf(false)

    val isStill: Boolean get() = !touched && !dragging && !flinging

    fun onTouch(pressed: Boolean) {
        if (pressed && !touched) flinging = false
        touched = pressed
    }

    override fun onPreScroll(
        available: Offset,
        source: NestedScrollSource,
    ): Offset {
        if (source == NestedScrollSource.UserInput) dragging = true
        return Offset.Zero
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        dragging = false
        flinging = true
        return Velocity.Zero
    }

    override suspend fun onPostFling(
        consumed: Velocity,
        available: Velocity,
    ): Velocity {
        flinging = false
        return Velocity.Zero
    }
}

/** Tells [stillness] whether a finger is down anywhere on this, before its content sees it, consuming nothing. */
internal fun Modifier.watchTouches(stillness: Stillness): Modifier =
    pointerInput(stillness) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                stillness.onTouch(event.changes.any { it.pressed })
            }
        }
    }

/** Whether focus is in a layer, kept outside composition. */
internal class HeldFocus {
    var has = false
}

/** The longest a cover that has left waits for the layer below to be still before it is disposed of anyway. */
internal const val COVER_TEARDOWN_TIMEOUT_MILLIS = 3_000L
