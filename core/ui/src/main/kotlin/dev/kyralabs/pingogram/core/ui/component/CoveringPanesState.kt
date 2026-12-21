package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.graphics.shapes.rectangle
import dev.kyralabs.pingogram.core.ui.trace.OpenChatTrace

/**
 * Where [CoveringPanes] stands: whether its cover is wanted ([isCovering]), how far in it is, and a back gesture
 * seeking its way out. [coversFully] is when the layer below costs nothing: the cover is in, settled, and no Back has
 * started. A cover that went out is kept composed until its teardown ([hasLeft]). Main thread only.
 */
@Stable
class CoveringPanesState(
    covering: Boolean = false,
) {
    /**
     * How far in the cover is: 0 out, 1 in; read in the draw phase. It never goes below 0: the cover is gone once its
     * alpha (this) reaches 0, so the way out ends there, where an underdamped spring would overshoot and run on.
     */
    internal val progress = Animatable(if (covering) 1f else 0f).apply { updateBounds(lowerBound = 0f) }

    /**
     * Stage 3.6: window bounds of the avatar the cover expands out of and
     * folds back into (AvatarOrigins), captured when it was tapped; null
     * keeps the centre band. Read in the draw phase.
     */
    var originRect by mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)

    /**
     * Stage 3.7: morph from the tapped avatar's actual polygon (circle,
     * cookie/petal, clover, rounded square) to the full-screen rectangle,
     * built once when the origin is captured, not per frame.
     */
    var originMorph by mutableStateOf<androidx.graphics.shapes.Morph?>(null)
        private set

    fun setOrigin(origin: dev.kyralabs.pingogram.core.ui.transition.AvatarOrigin?) {
        originRect = origin?.rect
        originMorph = origin?.let {
            androidx.graphics.shapes.Morph(
                it.polygon,
                androidx.graphics.shapes.RoundedPolygon.rectangle(
                    width = 1f, height = 1f, centerX = 0.5f, centerY = 0.5f,
                ),
            )
        }
    }

    /** The cover's own window offset, so [originRect] can be made local. */
    internal var coverOffset by mutableStateOf(androidx.compose.ui.geometry.Offset.Zero)

    /** Whether the cover is wanted. */
    var isCovering by mutableStateOf(covering)
        private set

    /** A back gesture's progress while one seeks the way out (0 to 1), null otherwise; read in the draw phase. */
    internal var backProgress by mutableStateOf<Float?>(null)
        private set

    /** Whether the cover leaves after a back gesture, so it keeps the gesture's scale and the layer below stays put. */
    internal var leavesByGesture by mutableStateOf(false)
        private set

    /** Where the back gesture was released, which the cover leaves from without a jump. */
    internal var releasedAt by mutableFloatStateOf(0f)
        private set

    /** The cover is in and settled and no Back has started: the layer below is not drawn, started or animated. */
    val coversFully: Boolean by derivedStateOf {
        isCovering && backProgress == null && progress.value == 1f && !progress.isRunning
    }

    /** The cover is on its way in: wanted, and still moving towards in. Not on its way out, nor once settled. */
    internal val isEntering: Boolean by derivedStateOf {
        isCovering && progress.isRunning && progress.targetValue == 1f
    }

    /**
     * Whether the layer below holds its endless animations still: while the cover comes in over it, so they take none
     * of the way in's frames; while it is covered fully; and from Back by the button until the way out's last frame,
     * so the layer it fades in on stays as first rendered. Not after a back gesture, which started and showed it at
     * full alpha from its first frame.
     */
    internal val holdsBelow: Boolean by derivedStateOf {
        isEntering || coversFully || (!isCovering && !leavesByGesture && progress.value > 0f)
    }

    /**
     * Whether the cover holds its endless animations still: from Back by the button, as what plays on its surfaces
     * does, so its layer stays as rendered in Back's first frame; after a back gesture only once it has left.
     */
    internal val holdsCover: Boolean by derivedStateOf { !isCovering && (!leavesByGesture || hasLeft) }

    /** Whether the cover went out and waits to be disposed of: from Back until [tearDown]. */
    private var teardownPending by mutableStateOf(false)

    /** Changes as a cover that has left goes or is wanted again, so it is never composed again in either case. */
    internal var generation by mutableIntStateOf(0)
        private set

    /** Whether the cover is composed: wanted, on its way out, or gone and waiting for its teardown. */
    val coverShown: Boolean by derivedStateOf { isCovering || progress.value > 0f || teardownPending }

    /**
     * The cover has gone from the screen and waits for its teardown: still composed, but neither laid out nor started.
     * Its composition is disposed of later ([tearDown]), so the frame that ends the way out does not also do that.
     */
    internal val hasLeft: Boolean by derivedStateOf { teardownPending && !isCovering && progress.value == 0f }

    /**
     * Stage 3.5: compose the cover (progress still 0, band closed) ahead of
     * [cover], so its first composition cost lands before the unfold clock
     * starts instead of eating the unfold's first frames.
     */
    fun beginCover() {
        if (hasLeft) generation++
        teardownPending = false
        isCovering = true
        backProgress = null
        leavesByGesture = false
    }

    /** Brings the cover in over the layer below on [spec]. */
    suspend fun cover(spec: AnimationSpec<Float>) {
        // One that has left is disposed of, never shown again: it stopped as it left, and a new one starts afresh.
        if (hasLeft) generation++
        teardownPending = false
        isCovering = true
        backProgress = null
        leavesByGesture = false
        OpenChatTrace.beginStep(OpenChatTrace.ENTER)
        try {
            progress.animateTo(1f, spec)
        } finally {
            OpenChatTrace.endStep(OpenChatTrace.ENTER)
        }
    }

    /** Takes the cover away on [spec] (Back by the button, or the end of a back gesture after [startBack]). */
    suspend fun uncover(spec: AnimationSpec<Float>) {
        teardownPending = coverShown
        isCovering = false
        leavesByGesture = backProgress != null
        releasedAt = backProgress ?: 0f
        backProgress = null
        // Stage 3.7 (返回闪退): a committed back gesture had seeked the
        // clip to 1-releasedAt, but progress still sat at 1; animating
        // from there jumped the cover back to full screen for a frame
        // before shrinking — the flash. Start from where the finger left it.
        if (leavesByGesture) progress.snapTo((1f - releasedAt).coerceIn(0f, 1f))
        progress.animateTo(0f, spec)
        leavesByGesture = false
    }

    /**
     * Disposes of the cover that has left, if it still has: [CoveringPanes] calls it once nothing moves. A new
     * [generation] too, as [cover] can come before the frame that disposes of it, and must not show it again.
     */
    internal fun tearDown() {
        if (!hasLeft) return
        teardownPending = false
        generation++
    }

    /** A back gesture began: from this frame the layer below is placed and started again, under the cover. */
    fun startBack() {
        backProgress = 0f
    }

    /** The back gesture is at [progress] (0 to 1); the cover follows it. */
    fun seekBack(progress: Float) {
        if (backProgress != null) backProgress = progress.coerceIn(0f, 1f)
    }

    /**
     * The back gesture was cancelled: the cover returns from where the gesture left it to in, on [spec], and the layer
     * below goes back to costing nothing once it is there. A new gesture ([startBack]) or [uncover] takes over from
     * wherever it is, once the caller has cancelled this.
     */
    suspend fun cancelBack(spec: AnimationSpec<Float>) {
        val from = backProgress ?: return
        animate(from, 0f, animationSpec = spec) { value, _ -> seekBack(value) }
        backProgress = null
    }
}
