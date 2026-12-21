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
import dev.kyralabs.pingogram.core.ui.theme.PageTransitionSession
import dev.kyralabs.pingogram.core.ui.theme.scaledToDistance
import dev.kyralabs.pingogram.core.ui.trace.OpenChatTrace

/**
 * Where [CoveringPanes] stands: whether its cover is wanted ([isCovering]), how far in it is, and a back gesture
 * seeking its way out. [coversFully] is when the layer below costs nothing: the cover is in, settled, and no Back has
 * started. A cover that went out is kept composed until its teardown ([hasLeft]). Main thread only.
 */
@Stable
class CoveringPanesState(
    covering: Boolean = false,
    drivesBar: Boolean = false,
) {
    /**
     * This cover's move as the shared [PageTransitionSession]: its progress is
     * [shownProgress] itself, so the band's clip, the predictive scale and the
     * floating bar's slide are lerps of literally one value, seeked by the back
     * gesture and continued from the release point. [CoveringPanes] registers it
     * while composed; it only drives the bar while the cover is on screen or moving.
     */
    val session =
        PageTransitionSession(
            drivesBar = drivesBar,
            initialProgress = if (covering) 1f else 0f,
            externalProgress = { shownProgress },
            externalMoving = { sessionMoving },
            externalCountsForBar = { isCovering || progress.value > 0f || backProgress != null },
        )

    /**
     * How far in the cover shows right now: the unfold/fold [progress], or under a back
     * gesture the band the finger has folded it to. The one p every part of the move reads.
     */
    val shownProgress: Float get() = backProgress?.let { 1f - it } ?: progress.value

    /** A move is running: unfolding (first-frame gate included), folding, or seeked by a gesture. */
    private val sessionMoving: Boolean
        get() = backProgress != null || (isCovering && !coversFully) || (!isCovering && progress.value > 0f)

    /**
     * How far in the cover is: 0 out, 1 in; read in the draw phase. It never goes below 0: the cover is gone once its
     * alpha (this) reaches 0, so the way out ends there, where an underdamped spring would overshoot and run on.
     */
    internal val progress = Animatable(if (covering) 1f else 0f).apply { updateBounds(lowerBound = 0f) }

    /** Whether the cover is wanted. */
    var isCovering by mutableStateOf(covering)
        private set

    /** How far out a back gesture has folded the cover's band (0 to 1), null otherwise; read in the draw phase. */
    internal var backProgress by mutableStateOf<Float?>(null)
        private set

    /** Whether the cover leaves after a back gesture, folding from where the finger released it. */
    internal var leavesByGesture by mutableStateOf(false)
        private set

    /** Where the back gesture was released, which the cover leaves from without a jump. */
    internal var releasedAt by mutableFloatStateOf(0f)
        private set

    /**
     * How far out the cover already was when the back gesture began (it can begin mid-unfold, or
     * mid-return from a cancelled gesture): the gesture's own progress maps onto what is left, so
     * the band never jumps back to full height to start folding.
     */
    private var backStart = 0f

    /**
     * Changes whenever a new back/cover/uncover takes over, so a cancelled animation's cleanup
     * never resets state its successor already owns.
     */
    private var backToken = 0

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
        backToken++
        backProgress = null
        leavesByGesture = false
    }

    /** Brings the cover in over the layer below on [spec]. */
    suspend fun cover(spec: AnimationSpec<Float>) {
        // One that has left is disposed of, never shown again: it stopped as it left, and a new one starts afresh.
        if (hasLeft) generation++
        teardownPending = false
        isCovering = true
        backToken++
        backProgress = null
        leavesByGesture = false
        OpenChatTrace.beginStep(OpenChatTrace.ENTER)
        try {
            // From wherever an interrupted fold left it, at the same uniform speed: the
            // duration scales to the distance left, never the full clock for a short tail.
            progress.animateTo(1f, spec.scaledToDistance(1f - progress.value))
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
        val token = ++backToken
        // The gesture seeked the same centre band the button folds (one transform,原路):
        // progress still sat at 1 while the band showed 1-releasedAt, so start the fold
        // from where the finger left it — no jump, and no second scale transform to drop.
        if (leavesByGesture) progress.snapTo((1f - releasedAt).coerceIn(0f, 1f))
        try {
            // Same uniform speed over whatever distance is left, however early Back came.
            progress.animateTo(0f, spec.scaledToDistance(progress.value))
        } finally {
            // Also when a new cover interrupted the fold: never leave the gesture flag
            // set for the next cover, unless a successor already owns the state.
            if (backToken == token) leavesByGesture = false
        }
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
        backToken++
        // From where the cover stands: mid-return from a cancelled gesture it keeps that
        // progress, mid-unfold it is already part-way out; only a settled cover starts at 0.
        backStart = backProgress ?: (1f - progress.value).coerceIn(0f, 1f)
        backProgress = backStart
    }

    /** The back gesture is at [progress] (0 to 1); the cover's band folds with it, over what was left. */
    fun seekBack(progress: Float) {
        if (backProgress != null) {
            backProgress = backStart + (1f - backStart) * progress.coerceIn(0f, 1f)
        }
    }

    /**
     * The back gesture was cancelled: the cover returns from where the gesture left it to in, on [spec], and the layer
     * below goes back to costing nothing once it is there. A new gesture ([startBack]) or [uncover] takes over from
     * wherever it is, once the caller has cancelled this.
     */
    suspend fun cancelBack(spec: AnimationSpec<Float>) {
        val from = backProgress ?: return
        val token = backToken
        try {
            // The band re-expands at the unfold's uniform speed over the distance the
            // gesture had folded it. It writes backProgress directly: seekBack would map
            // the value through backStart a second time.
            animate(from, 0f, animationSpec = spec.scaledToDistance(from)) { value, _ ->
                if (backToken == token) backProgress = value
            }
            // The band is full again; let progress catch up invisibly before the gesture
            // state clears, in case the gesture interrupted the unfold itself.
            if (backToken == token) progress.snapTo(1f)
        } finally {
            // Cancelled by a new gesture or Back, the successor owns backProgress; only
            // a return that still owns it clears it, so the cover never sticks folded.
            if (backToken == token) backProgress = null
        }
    }
}
