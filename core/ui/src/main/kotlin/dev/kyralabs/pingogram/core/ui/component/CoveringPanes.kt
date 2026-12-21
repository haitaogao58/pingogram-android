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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.material3.toPath
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalFocusManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.kyralabs.pingogram.core.ui.navigation.Covered
import dev.kyralabs.pingogram.core.ui.theme.predictiveBackScale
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
 * and down until it fills the screen, [below] fading and settling back under it; Back by the button folds it back
 * into the centre, and a back gesture scales the cover with the gesture over [below], which stays as it is. All of
 * it in graphics layers, read in the draw phase: no frame of it composes, relayouts, or resizes a backdrop
 * recording — only the cover layer's clip and the layers' alpha/scale move.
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
        modifier.watchTouches(stillness).onGloballyPositioned {
            state.coverOffset = it.positionInWindow()
        },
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
        val back = state.backProgress
        val origin = state.originRect
        if (origin != null && (back != null || state.leavesByGesture || state.progress.value < 1f)) {
            // Stage 3.6: expand out of the tapped avatar and fold back
            // into it, the clip rect lerping linearly between the avatar
            // and the full window. A back gesture seeks the same clip
            // with the finger (原样回退, 跟手); the content inside never
            // moves, scales or fades, and the list below stays opaque —
            // no overlay, no crossfade, no blank frame (stage 3.3).
            val p = when {
                back != null -> (1f - back).coerceIn(0f, 1f)
                else -> state.progress.value.coerceIn(0f, 1f)
            }
            if (p < 1f) {
                clip = true
                shape = OriginExpandShape(p, origin.translate(-state.coverOffset), state.originMorph)
            }
        } else if (back != null || state.leavesByGesture) {
            val scale = predictiveBackScale(back ?: state.releasedAt)
            scaleX = scale
            scaleY = scale
        } else {
            // Unfold from the centre: clip to a rounded band that grows up
            // and down with the progress (overshoot past 1 just unclips), the
            // content itself undistorted and never relaid out.
            val progress = state.progress.value
            if (progress < 1f) {
                clip = true
                shape = CenterBandShape(progress.coerceIn(0f, 1f))
            }
            // No scale (stage 3.5): scaling the cover moved its content and
            // its translucent sheet against the static aurora behind it —
            // the background lag the owner recorded. The band clip is the
            // only motion; everything inside it is already in place.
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
 * Stage 3.6: the clip that grows from the tapped avatar's rect to the
 * whole window (and shrinks back into it), corner radius morphing from
 * the avatar's circle to square. Linear in [progress]: uniform speed is
 * the owner's first standard (线性), so no spring shapes the reveal.
 */
private class OriginExpandShape(
    private val progress: Float,
    private val origin: androidx.compose.ui.geometry.Rect,
    private val morph: androidx.graphics.shapes.Morph?,
) : Shape {
    @OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
    override fun createOutline(
        size: androidx.compose.ui.geometry.Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val p = progress
        val left = origin.left * (1f - p)
        val top = origin.top * (1f - p)
        val right = origin.right + (size.width - origin.right) * p
        val bottom = origin.bottom + (size.height - origin.bottom) * p
        if (morph == null) {
            val radius = (origin.width / 2f) * (1f - p)
            return Outline.Rounded(
                RoundRect(left, top, right, bottom, CornerRadius(radius.coerceAtLeast(0f))),
            )
        }
        // Stage 3.7 (和头像一样的形状扩散): the clip is the avatar's own
        // polygon morphing to a rectangle while its bounds grow linearly
        // from the avatar rect to the window. At p=0 it is exactly the
        // avatar's silhouette (circle / cookie petal / clover / rounded
        // square, placed as Material's toShape places it: scaled, centred);
        // Back runs the same morph in reverse into the avatar.
        val path = morph.toPath(p, androidx.compose.ui.graphics.Path())
        path.transform(
            androidx.compose.ui.graphics.Matrix().apply {
                scale(x = right - left, y = bottom - top)
            },
        )
        val bounds = path.getBounds()
        path.translate(
            androidx.compose.ui.geometry.Offset(
                (left + right) / 2f - bounds.center.x,
                (top + bottom) / 2f - bounds.center.y,
            ),
        )
        return Outline.Generic(path)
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

        // With an avatar origin the fold-back clip is the exit; fading
        // too would ghost the chat over the list (stage 3.5).
        leavesByGesture -> if (originRect != null) 1f else progress

        // Stage 3.5: opaque from the first frame. Alpha = progress made the
        // whole chat translucent over the list for the whole unfold — the
        // double-exposure ghost in the owner's recordings. The growing
        // band is the reveal; it needs no fade.
        isCovering -> 1f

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
