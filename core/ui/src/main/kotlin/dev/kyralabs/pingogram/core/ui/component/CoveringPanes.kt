package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.kyralabs.pingogram.core.ui.navigation.Covered
import dev.kyralabs.pingogram.core.ui.theme.PREDICTIVE_FOLD_MIN_SCALE
import dev.kyralabs.pingogram.core.ui.theme.PageTransition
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
 * Stage 3.3 (owner direction): the cover unfolds from the centre of the window, a rounded centre band growing up
 * and down until it fills the screen, [below] staying put under it; Back by the button folds it back into the
 * centre at the same uniform speed, and a back gesture folds the same band with the finger over [below]. One
 * transform, one linear clock,原路逆向. All of it in graphics layers, read in the draw phase: no frame of it
 * composes, relayouts, or resizes a backdrop recording — only the cover layer's clip moves.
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
    // The cover's session is live while it is composed: the bar, the sheets' backing
    // and the tab freeze all read its one progress (see CoveringPanesState.session).
    DisposableEffect(state) {
        PageTransition.register(state.session)
        onDispose { PageTransition.unregister(state.session) }
    }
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
                ) {
                    // While the band is still unfolding, the cover's controls outside it
                    // are invisible but would otherwise be touchable (clip does not crop
                    // hit testing): the content takes touches only once it has landed,
                    // or while a back gesture holds it. TakesTouches still shields the
                    // list below for the whole way in.
                    val contentTouchable by remember(state) {
                        derivedStateOf { !state.isCovering || state.coversFully || state.backProgress != null }
                    }
                    Layout(
                        content = {
                            Box(Modifier.fillMaxSize())
                            Box(Modifier.zeroHitUnless { contentTouchable }) { cover() }
                        },
                    ) { measurables, constraints ->
                        val spacer = measurables[0].measure(constraints)
                        val content = measurables[1].measure(constraints)
                        layout(spacer.width, spacer.height) {
                            spacer.place(0, 0)
                            content.place(0, 0)
                        }
                    }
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

/** The layer below's part: shared axis X's outgoing half while the cover comes in or leaves by the button. */
private fun Modifier.belowMotion(state: CoveringPanesState): Modifier =
    graphicsLayer {
        // Stage 3.5: the layer below does not move or fade at all while the
        // cover unfolds. It used to settle back (scale) and fade on the
        // spring while the cover band grew on the same spring and the
        // aurora behind both stood still — three speeds on screen, read as
        // 背景有延迟 plus a ghost of both pages. Now one thing moves: the
        // opaque band, at one linear speed. Fully covered, alpha 0 keeps
        // the covered layer undrawn as before.
        alpha = if (state.coversFully) 0f else 1f
    }

/** How far the layer below has gone out with the cover (0 to 1): its alpha is 1 less this. Read in the draw phase. */
internal fun CoveringPanesState.belowShift(): Float =
    when {
        leavesByGesture || backProgress != null -> 0f
        else -> progress.value
    }

/**
 * The cover's part: shared axis X's incoming half, or with a back gesture its scale, opaque while the gesture is held,
 * following the gesture and then leaving from where it was released.
 */
private fun Modifier.coverMotion(state: CoveringPanesState): Modifier =
    graphicsLayer {
        // One transform for every way in and out: the rounded centre band.
        // Unfolding, it grows up and down with the progress; a back gesture
        // folds the same band with the finger (原路逆向, 跟手), and committing
        // it continues the fold from the release point. It used to scale
        // with the gesture and only clip on release — two transforms, and a
        // visible jump at the hand-off. Content is never distorted or
        // relaid out; only the clip moves.
        val back = state.backProgress
        // The session's one p: clip, scale and the floating bar all lerp this value.
        val shown = state.shownProgress
        if (shown < 1f) {
            clip = true
            shape = CenterBandShape(shown.coerceIn(0f, 1f))
        }
        if (back != null || state.leavesByGesture) {
            // The same progress drives a slight scale, so the folding page reads as one
            // floating glass layer; committing or cancelling continues it without a jump.
            val scale = 1f - (1f - PREDICTIVE_FOLD_MIN_SCALE) * (1f - shown.coerceIn(0f, 1f))
            scaleX = scale
            scaleY = scale
        }
        alpha = state.coverAlpha()
    }

/**
 * The centre band the cover is clipped to while it unfolds (stage 3.3): inset
 * from the top and bottom by half the unrevealed height, a little from the
 * sides, with corners that square off as it fills the window.
 */
private class CenterBandShape(private val progress: Float) : Shape {
    override fun createOutline(
        size: androidx.compose.ui.geometry.Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val insetY = size.height * (1f - progress) / 2f
        val insetX = size.width * 0.04f * (1f - progress)
        val radius = with(density) { 28.dp.toPx() } * (1f - progress)
        return Outline.Rounded(
            RoundRect(
                left = insetX,
                top = insetY,
                right = size.width - insetX,
                bottom = size.height - insetY,
                cornerRadius = CornerRadius(radius),
            ),
        )
    }
}

/**
 * The cover's alpha, read in the draw phase. From Back by the button it stays under [LEAVING_ALPHA], so Back's first
 * frame, which draws the cover anyway, draws it into its layer, and the next one, which draws the layer below's for the
 * first time, only places it: the two first renders never share a frame.
 */
internal fun CoveringPanesState.coverAlpha(): Float {
    val progress = progress.value
    val back = backProgress
    return when {
        // Opaque while the gesture is held, so the list below shows around the cover rather than through it (§5).
        back != null -> 1f

        // The fold-back clip is the exit; fading too would ghost the
        // chat over the list (stage 3.5).
        leavesByGesture -> 1f

        // Stage 3.5: opaque from the first frame. Alpha = progress made the
        // whole chat translucent over the list for the whole unfold — the
        // double-exposure ghost in the owner's recordings. The growing
        // band is the reveal; it needs no fade.
        isCovering -> 1f

        else -> if (progress > 0f) LEAVING_ALPHA else 0f
    }
}

/** Reports a zero size while [touchable] is false, its content still drawn overflowing it: drawn, never hit. */
private fun Modifier.zeroHitUnless(touchable: () -> Boolean): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        if (touchable()) {
            layout(placeable.width, placeable.height) { placeable.place(0, 0) }
        } else {
            layout(0, 0) { placeable.place(0, 0) }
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
