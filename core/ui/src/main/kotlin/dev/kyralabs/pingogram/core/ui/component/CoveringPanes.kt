package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.kyralabs.pingogram.core.ui.navigation.Covered
import dev.kyralabs.pingogram.core.ui.theme.PAGE_DIM_ALPHA
import dev.kyralabs.pingogram.core.ui.theme.PAGE_PARALLAX_FRACTION
import dev.kyralabs.pingogram.core.ui.trace.CloseChatTrace
import dev.kyralabs.pingogram.core.ui.trace.TeardownTrace
import dev.kyralabs.pingogram.core.ui.transition.LocalAnimationsPaused
import dev.kyralabs.pingogram.core.ui.transition.LocalCoverSettled

/**
 * Two layers, [cover] drawn over [below] while [state] covers (`docs/adr/0049-chat-list-under-the-conversation.md`):
 * [below] stays composed under it, so going back composes nothing. While the cover fully covers it ([coversFully]),
 * [below] stays laid out with its drawing recorded, under a layer at alpha 0 that is never drawn, its own lifecycle is
 * held at CREATED, so its lifecycle-aware collections stop, and its endless animations hold still; from the first
 * frame of Back it is started again and only its layer's alpha changes. While the cover is wanted, no screen reader,
 * focus or touch reaches [below].
 *
 * Stage 4.0: the cover is one opaque page layer sliding full-width from the end edge (PageMotion.kt),
 * Back slides it back out the same way, and a back gesture seeks that same slide with the finger.
 * Stage 4.1b adds the depth the frozen-below version lacked (on device it read mechanical and cheap):
 * [below] parallaxes a quarter width towards the start edge under a dimming scrim, the cover's leading
 * edge casts a soft shadow, and its start corners round only while a back gesture seeks — cover,
 * parallax, dim, shadow and corners all read the one progress, in graphics layers, in the draw phase:
 * no frame composes, relayouts, or resizes a backdrop recording. Still no clip band, scale or fade, so
 * nothing ghosts and the background (painted in the cover's own root) travels with the foreground.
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
        // The dimming scrim over the layer below (stage 4.1b): black at
        // PAGE_DIM_ALPHA once covered, lifting as the cover leaves. Under
        // the settled cover it is never seen, so it draws nothing then.
        // No pointer input: it is paint, not a surface.
        if (state.coverShown) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = if (state.coversFully) 0f else PAGE_DIM_ALPHA * state.coveredFraction()
                    }.background(Color.Black),
            )
        }
        if (state.coverShown) {
            key(state.generation) {
                // Stage 6.5: heavy cover content (a conversation's
                // messages) waits for the slide to nearly settle
                // (eased progress 0.92, the slow tail of the iOS curve)
                // instead of composing in its first frames; the slide
                // itself starts at once and stays with the finger.
                val coverSettled = remember(state) {
                    { state.coversFully || (state.isCovering && state.progress.value >= 0.92f) }
                }
                CoverLayer(
                    state,
                    Modifier
                        .then(if (state.isCovering) TakesTouches else Modifier)
                        .coverMotion(state),
                ) {
                    CompositionLocalProvider(LocalCoverSettled provides coverSettled) { cover() }
                }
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
@Composable
private fun Modifier.belowMotion(state: CoveringPanesState): Modifier {
    val layoutDirection = androidx.compose.ui.platform.LocalLayoutDirection.current
    return graphicsLayer {
        alpha = if (state.coversFully) 0f else 1f
        // Parallax (stage 4.1b): the layer below drifts a quarter width
        // towards the start edge as the cover takes it, and returns as
        // the cover leaves — the same fraction the dim reads.
        val direction = if (layoutDirection == LayoutDirection.Ltr) 1f else -1f
        translationX = -direction * state.coveredFraction() * PAGE_PARALLAX_FRACTION * size.width
    }
}

/**
 * How covered the layer below is (0 showing, 1 fully under the cover),
 * read in the draw phase: the cover's progress, or one less the back
 * gesture's seek while a finger holds the way out.
 */
internal fun CoveringPanesState.coveredFraction(): Float =
    when (val back = backProgress) {
        null -> progress.value
        else -> 1f - back
    }.coerceIn(0f, 1f)

/**
 * The cover's part (stage 4.0): one horizontal offset from one progress. Entering,
 * [CoveringPanesState.progress] runs 0 to 1 and the cover slides in from the end edge; leaving by Back it
 * runs back and the cover slides out the way it came; a back gesture seeks the same slide
 * ([CoveringPanesState.backProgress] is the fraction of the width the finger has taken it), and committing
 * continues from there without a jump ([CoveringPanesState.uncover] snaps the progress to where the finger
 * left it). Opaque throughout: the cover's root paints its own background, so the list below never shows
 * through it, and the exposed list is touchable the moment the slide uncovers it.
 */
@Composable
private fun Modifier.coverMotion(state: CoveringPanesState): Modifier {
    val layoutDirection = androidx.compose.ui.platform.LocalLayoutDirection.current
    val density = LocalDensity.current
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
        // parallaxing one below (stage 4.1b: ~12 dp, alpha ~0.10, the
        // sisters' middle value); at rest there is no shadow.
        val travelling = outFraction > 0f && outFraction < 1f
        shadowElevation = if (travelling) with(density) { COVER_SHADOW_ELEVATION.toPx() } else 0f
        ambientShadowColor = Color.Black.copy(alpha = COVER_SHADOW_ALPHA)
        spotShadowColor = Color.Black.copy(alpha = COVER_SHADOW_ALPHA)
        // Corners round only while a back gesture seeks (and through its
        // committed way out, so they never snap square mid-slide); a
        // pushed or button-popped page is square, as iOS's is.
        val corner =
            if (back != null || state.leavesByGesture) {
                COVER_GESTURE_CORNER * outFraction
            } else {
                0.dp
            }
        shape =
            if (corner > 0.dp) {
                RoundedCornerShape(topStart = corner, bottomStart = corner)
            } else {
                RectangleShape
            }
        clip = corner > 0.dp
        alpha = state.coverAlpha()
    }
}

/** The sliding cover's leading-edge shadow elevation (a soft edge, not a drop shadow). */
private val COVER_SHADOW_ELEVATION = 12.dp

/** The leading-edge shadow's alpha: present enough to separate layers, never a dark band. */
private const val COVER_SHADOW_ALPHA = 0.10f

/** The cover's start-corner radius at a full predictive-back seek. */
private val COVER_GESTURE_CORNER = 20.dp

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
