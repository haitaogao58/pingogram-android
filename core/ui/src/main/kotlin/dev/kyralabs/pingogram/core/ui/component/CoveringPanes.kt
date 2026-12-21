package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.kyralabs.pingogram.core.ui.navigation.Covered
import dev.kyralabs.pingogram.core.ui.trace.CloseChatTrace
import dev.kyralabs.pingogram.core.ui.trace.TeardownTrace
import dev.kyralabs.pingogram.core.ui.transition.LocalAnimationsPaused

/**
 * Two layers, [cover] drawn over [below] while [state] covers (`docs/adr/0049-chat-list-under-the-conversation.md`):
 * [below] stays composed under it, so going back composes nothing. While the cover fully covers it ([coversFully]),
 * [below] stays laid out with its drawing recorded, under a layer at alpha 0 that is never drawn, its own lifecycle is
 * held at CREATED, so its lifecycle-aware collections stop, and its endless animations hold still; from the first
 * frame of Back it is started again and only its layer's alpha changes. While the cover is wanted, no screen reader,
 * focus or touch reaches [below].
 *
 * Stage 4.0: the cover is one opaque page layer and only its horizontal offset moves — it slides in
 * full-width from the end edge at one linear speed (PageMotion.kt), Back slides it back out the same way,
 * and a back gesture seeks that same slide with the finger. No clip band, no scale, no fade: [below] does
 * not move or fade while the cover travels, so nothing ghosts and the background (painted in the cover's
 * own root) travels with the foreground. All of it in graphics layers, read in the draw phase: no frame
 * composes, relayouts, or resizes a backdrop recording.
 *
 * A cover that has gone out stays composed, stopped and neither laid out nor drawn ([CoverLayer]); its composition,
 * and the view models it holds, are disposed of in a later frame, once no finger, scroll or fling moves [below]
 * ([tearDownOnceStill]), so the frame that ends the way out does not also do that. Covered again before then, a new
 * cover replaces it.
 */
@Composable
fun CoveringPanes(
    state: CoveringPanesState,
    below: @Composable () -> Unit,
    cover: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Focus in the layer below leaves it as the cover comes, and any that enters it while covered (its own request)
    // leaves at once; focus elsewhere (the cover's own) is left alone.
    val focusManager = LocalFocusManager.current
    val belowFocus = remember { HeldFocus() }
    LaunchedEffect(state.isCovering) {
        if (state.isCovering && belowFocus.has) focusManager.clearFocus(force = true)
    }
    val stillness = remember { Stillness() }
    LaunchedEffect(state, stillness) { tearDownOnceStill(state, stillness) }
    Box(
        modifier.watchTouches(stillness),
    ) {
        CoveredLayer(state) {
            Box(
                Modifier
                    .onFocusChanged {
                        belowFocus.has = it.hasFocus
                        if (it.hasFocus && state.isCovering) focusManager.clearFocus(force = true)
                    }.then(if (state.isCovering) Covered else Modifier)
                    .belowMotion(state)
                    .nestedScroll(stillness),
            ) { below() }
        }
        if (state.coverShown) {
            key(state.generation) {
                CoverLayer(
                    state,
                    Modifier
                        .then(if (state.isCovering) TakesTouches else Modifier)
                        .coverMotion(state),
                    cover,
                )
            }
        }
    }
}

/**
 * [content] with a lifecycle of its own, its parent's held at CREATED while [state] covers it fully, and its endless
 * animations held still then, on the cover's way in, and on its way out by the button
 * ([CoveringPanesState.holdsBelow]). It stays laid out under the cover, so its recorded drawing is kept and Back's
 * first frame lays out and records none of it again; only its layer's alpha changes ([belowMotion]), and nothing in it
 * renders that layer again until the way out ends.
 */
@Composable
private fun CoveredLayer(
    state: CoveringPanesState,
    content: @Composable () -> Unit,
) {
    val parent = LocalLifecycleOwner.current
    // Held from the start when it starts covered (restored), so its collections never start.
    val owner =
        remember(parent) {
            CappedLifecycleOwner(parent).apply {
                cap = if (state.coversFully) Lifecycle.State.CREATED else Lifecycle.State.RESUMED
            }
        }
    DisposableEffect(owner) {
        owner.attach()
        onDispose { owner.detach() }
    }
    LaunchedEffect(owner, state) {
        snapshotFlow { state.coversFully }.collect { fully ->
            when {
                fully -> {
                    owner.cap = Lifecycle.State.CREATED
                }

                owner.cap != Lifecycle.State.RESUMED -> {
                    TeardownTrace.section(CloseChatTrace.LIST_RESUME) { owner.cap = Lifecycle.State.RESUMED }
                }
            }
        }
    }
    // Under an alpha of 0 its layer is never drawn, but anything that changes in it is recorded again: what animates
    // for ever would be recorded for every frame under the cover, and render its layer again in each frame it fades in.
    val outer = LocalAnimationsPaused.current
    val paused = remember(state, outer) { { state.holdsBelow || outer() } }
    Layout(
        content = {
            CompositionLocalProvider(
                LocalLifecycleOwner provides owner,
                LocalAnimationsPaused provides paused,
                content = content,
            )
        },
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints) }
        val width = placeables.maxOfOrNull { it.width } ?: constraints.minWidth
        val height = placeables.maxOfOrNull { it.height } ?: constraints.minHeight
        layout(width, height) { placeables.forEach { it.place(0, 0) } }
    }
}

/** The layer below's part: still and opaque while the cover travels; undrawn once fully covered. */
private fun Modifier.belowMotion(state: CoveringPanesState): Modifier =
    graphicsLayer {
        alpha = if (state.coversFully) 0f else 1f
    }

/** How far the layer below has gone out with the cover (0 to 1): its alpha is 1 less this. Read in the draw phase. */
internal fun CoveringPanesState.belowShift(): Float =
    when {
        leavesByGesture || backProgress != null -> 0f
        else -> progress.value
    }

/**
 * The cover's part (stage 4.0): one horizontal offset from one progress. Entering,
 * [CoveringPanesState.progress] runs 0 to 1 and the cover slides in from the end edge; leaving by Back it
 * runs back and the cover slides out the way it came; a back gesture seeks the same slide
 * ([CoveringPanesState.backProgress] is the fraction of the width the finger has taken it), and committing
 * continues from there without a jump ([CoveringPanesState.uncover] snaps the progress to where the finger
 * left it). Opaque throughout: the cover's root paints its own background, so the list below never shows
 * through it, and the exposed list is touchable the moment the slide uncovers it.
 */
@androidx.compose.runtime.Composable
private fun Modifier.coverMotion(state: CoveringPanesState): Modifier {
    val layoutDirection = androidx.compose.ui.platform.LocalLayoutDirection.current
    return graphicsLayer {
        val back = state.backProgress
        val outFraction =
            when {
                back != null -> back
                else -> 1f - state.progress.value
            }.coerceIn(0f, 1f)
        val direction = if (layoutDirection == LayoutDirection.Ltr) 1f else -1f
        translationX = direction * outFraction * size.width
        // The leading edge's shadow separates the sliding page from the
        // still one below, as official Telegram's container does; at rest
        // there is no shadow.
        shadowElevation = if (outFraction > 0f) COVER_SHADOW_ELEVATION_PX else 0f
        shape = RectangleShape
        alpha = state.coverAlpha()
    }
}

/** The sliding cover's leading-edge shadow elevation, in pixels (a soft edge, not a drop shadow). */
private const val COVER_SHADOW_ELEVATION_PX = 24f

/**
 * The cover's alpha, read in the draw phase: opaque whenever any of it is on screen. From Back by the button
 * it stays under [LEAVING_ALPHA] so the cover keeps its own layer for the whole way out (Back's first frame
 * draws it into its layer, the next only places it, and the list's first render never shares a frame with it).
 */
internal fun CoveringPanesState.coverAlpha(): Float {
    val progress = progress.value
    return when {
        isCovering || backProgress != null || leavesByGesture -> 1f
        else -> if (progress > 0f) LEAVING_ALPHA else 0f
    }
}

/**
 * Takes every touch on the cover, so none reaches the layer below while the cover is wanted: the cover is the sibling
 * on top, and a touch goes to the topmost sibling it hits only. It does not consume them. Its pass runs after the
 * cover's content has seen each change, and the content's gesture detectors look again in the final pass: a scroll
 * whose first moves stay under touch slop, or a tap that moves a little, would find them consumed and stop.
 */
private val TakesTouches =
    Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) awaitPointerEvent()
        }
    }

/** Under 1, so the cover has a layer of its own, by less than half of a colour step of 8 bits: nothing shows it. */
internal const val LEAVING_ALPHA = 1f - 1f / 512
