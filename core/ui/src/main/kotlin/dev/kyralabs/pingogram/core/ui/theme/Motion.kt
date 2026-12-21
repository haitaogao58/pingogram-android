package dev.kyralabs.pingogram.core.ui.theme

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.PathEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandIn
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.material3.MotionScheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.glass.GlassSprings
import kotlin.math.sign

/**
 * How far content travels in a Material shared axis transition (`docs/DESIGN_SYSTEM.md` §5): it slides this distance
 * while it fades, on a `MaterialTheme.motionScheme` spatial spring.
 */
val SharedAxisDistance: Dp = 30.dp

/**
 * Material's shared axis on X (§5), for a screen pushed above another and back: the incoming screen slides in by
 * [distance] pixels ([SharedAxisDistance]) on the [motionScheme]'s default spatial spring and fades in on its default
 * effects spring, from the end edge going [forward] and from the start edge going back, as the outgoing one leaves the
 * other way with [sharedAxisXExit]. Start and end follow the layout direction, so right-to-left layouts mirror it.
 */
fun AnimatedContentTransitionScope<*>.sharedAxisXEnter(
    motionScheme: MotionScheme,
    distance: Int,
    forward: Boolean,
): EnterTransition =
    slideIntoContainer(
        towards = if (forward) SlideDirection.Start else SlideDirection.End,
        animationSpec = motionScheme.defaultSpatialSpec(),
        initialOffset = { fullOffset -> fullOffset.sign * distance },
    ) + fadeIn(motionScheme.defaultEffectsSpec())

/**
 * The outgoing half of a shared axis on X ([sharedAxisXEnter]): the screen slides [distance] pixels towards the start
 * going [forward], towards the end going back, on the default spatial spring, and fades out on the fast effects spring.
 */
fun AnimatedContentTransitionScope<*>.sharedAxisXExit(
    motionScheme: MotionScheme,
    distance: Int,
    forward: Boolean,
): ExitTransition =
    slideOutOfContainer(
        towards = if (forward) SlideDirection.Start else SlideDirection.End,
        animationSpec = motionScheme.defaultSpatialSpec(),
        targetOffset = { fullOffset -> fullOffset.sign * distance },
    ) + fadeOut(motionScheme.fastEffectsSpec())

/**
 * Stage 3.3 (owner direction): a pushed screen unfolds from the centre of the
 * window, growing up and down until it fills it, instead of sliding in from
 * the end edge; leaving, it folds back into the centre. [expandVertically]
 * from the centre reveals the already-measured screen through a growing
 * centre band: the content is measured once at full size and only its
 * placement and clip move, so no frame relayouts the screen or resizes its
 * backdrop recording.
 */
fun centerExpandEnter(motionScheme: MotionScheme): EnterTransition =
    // No fade: the screens are translucent over the shell aurora, so a fading
    // band over a fading screen below double-exposes both (the ghosting the
    // owner recorded returning from search, stage 3.3). The band is opaque;
    // the screen below stays opaque under it until it is covered.
    // Stage 3.4: KSU Manager pager spring (stiffness 322.2, damping 0.9)
    // via GlassSprings.navEnter, plus a slight opaque scale so the page
    // settles into place instead of only clipping open. No fade (above).
    // Stage 3.5 (owner: 线性！): uniform-speed unfold, no scale. The spring
    // raced then crawled and the 0.96 scale slid the page against the
    // static aurora — 背景有延迟. One linear band, nothing else moves.
    expandVertically(
        animationSpec = tween(durationMillis = 300, easing = LinearEasing),
        expandFrom = Alignment.CenterVertically,
        clip = true,
    )

/**
 * Stage 3.6: a pushed page expands out of the tapped avatar/badge at
 * window fraction ([fractionX], [fractionY]) and folds back into it,
 * linearly and opaquely over the still-opaque page below. This is the
 * manual-origin replacement for the full-screen shared-bounds container
 * transform that blanked/ghosted on search return (stage 3.3): the
 * destination is measured once at full size and only the expanding clip
 * moves, nothing is drawn in a shared overlay and nothing crossfades.
 * Official Compose shared elements (SharedTransitionLayout/sharedBounds)
 * remain in use for media, where both sides are small.
 */
fun originExpandEnter(fractionX: Float, fractionY: Float): EnterTransition =
    expandIn(
        animationSpec = tween(durationMillis = 300, easing = LinearEasing),
        expandFrom = OriginAlignment(fractionX, fractionY),
        clip = true,
    )

/** The outgoing half of [originExpandEnter]: folds back into the avatar. */
fun originExpandExit(fractionX: Float, fractionY: Float): ExitTransition =
    shrinkOut(
        animationSpec = tween(durationMillis = 260, easing = LinearEasing),
        shrinkTowards = OriginAlignment(fractionX, fractionY),
        clip = true,
    )

/** Alignment at a window fraction: the expanding box stays centred on it. */
private class OriginAlignment(
    private val fractionX: Float,
    private val fractionY: Float,
) : Alignment {
    override fun align(size: IntSize, space: IntSize, layoutDirection: androidx.compose.ui.unit.LayoutDirection): IntOffset =
        IntOffset(
            x = (fractionX * space.width - fractionX * size.width).toInt(),
            y = (fractionY * space.height - fractionY * size.height).toInt(),
        )
}

/** The outgoing half of [centerExpandEnter]: the screen folds back into the centre band and fades, on the fast
 * spatial spring so its touchable band shrinks away promptly and the screen below is usable at once (stage 3.3). */
fun centerExpandExit(motionScheme: MotionScheme): ExitTransition =
    shrinkVertically(
        animationSpec = tween(durationMillis = 260, easing = LinearEasing),
        shrinkTowards = Alignment.CenterVertically,
        clip = true,
    )

/**
 * Material's fade-through (§5), between content of the same level (tabs, folders): the incoming content fades in on
 * the [motionScheme]'s default effects spring while it grows from [FADE_THROUGH_INITIAL_SCALE] on its default spatial
 * spring, as the outgoing content leaves with [fadeThroughExit]. Springs cannot be delayed, so the faster exit spring
 * stands in for the spec's sequential timing.
 */
fun fadeThroughEnter(motionScheme: MotionScheme): EnterTransition =
    fadeIn(motionScheme.defaultEffectsSpec()) +
        // Stage 1.2 Q-elastic (owner direction), stage 2 naturalised and
        // slider-driven: tab/folder switches pop in on the GlassSprings pop
        // spring, not a stiff spatial tween.
        scaleIn(GlassSprings.pop, initialScale = FADE_THROUGH_INITIAL_SCALE)

/** The outgoing half of a fade-through ([fadeThroughEnter]): a fade out on the [motionScheme]'s fast effects spring. */
fun fadeThroughExit(motionScheme: MotionScheme): ExitTransition = fadeOut(motionScheme.fastEffectsSpec())

/** The scale incoming content grows from in a fade-through ([fadeThroughEnter]): 92%. */
const val FADE_THROUGH_INITIAL_SCALE = 0.9f

/**
 * The screen a predictive back gesture leaves (§5): it shrinks to 90% on the [motionScheme]'s default spatial spring,
 * opaque, so the screen it goes back to shows around it rather than through it ([predictiveBackPopEnter]), and fades
 * only at the end ([predictiveBackFade]).
 *
 * Navigation seeks the transition with the gesture's progress, playing it as far into its time as the gesture has
 * come, and after the release plays the rest at the same pace. So the spring sets how the screen shrinks with the
 * finger, and the fade, held until [PREDICTIVE_BACK_FADE_FROM] of that time, ends the screen once it has let go rather
 * than cutting it.
 */
fun predictiveBackPopExit(motionScheme: MotionScheme): ExitTransition {
    val scale = motionScheme.defaultSpatialSpec<Float>()
    return scaleOut(scale, targetScale = PREDICTIVE_BACK_MIN_SCALE) + fadeOut(predictiveBackFade(scale))
}

/**
 * The screen a predictive back gesture goes back to ([predictiveBackPopExit]): already in place and opaque beneath the
 * one leaving, so a single layer fades.
 */
fun predictiveBackPopEnter(): EnterTransition = EnterTransition.None

/**
 * The scale of a surface that follows a predictive back gesture (§5): from 100% down to 90% as the gesture
 * [progress]es from 0 to 1, along Material's back-progress curve, the one Material 3 components apply to back events.
 */
fun predictiveBackScale(progress: Float): Float =
    1f - (1f - PREDICTIVE_BACK_MIN_SCALE) * PredictiveBackEasing.transform(progress.coerceIn(0f, 1f))

/**
 * Scales this content with a predictive back gesture ([predictiveBackScale]). [progress] is read in the draw phase,
 * so following the gesture never recomposes (`docs/PERFORMANCE.md` §4).
 */
fun Modifier.predictiveBackScale(progress: () -> Float): Modifier =
    graphicsLayer {
        val scale = predictiveBackScale(progress())
        scaleX = scale
        scaleY = scale
    }

internal const val PREDICTIVE_BACK_MIN_SCALE = 0.9f

/**
 * Travel under this many pixels cannot be seen (`docs/adr/0053-media-viewer-flight.md`, decision 11): where a spatial
 * spring that moves pixels is at rest, and the smallest corner radius worth clipping.
 */
const val MOTION_REST_THRESHOLD_PX = 0.5f

// androidx.compose.material3.internal.PredictiveBack: the curve of Material's predictive back motion. Not a spec
// but how far a surface scales for how far the gesture has come, which the gesture drives and no spring can express.
private val PredictiveBackEasing = CubicBezierEasing(0.1f, 0.1f, 0f, 1f)

/*
 * Material 3's easing tokens, for the illustrations' loops and fades (`docs/adr/0046-illustrations.md`, point 5), where
 * a spring cannot follow a keyframe's timing. Their values are Material Components for Android's generated M3 tokens
 * (`m3_sys_motion_easing_*` in
 * https://github.com/material-components/material-components-android/blob/master/lib/java/com/google/android/material/motion/res/values/tokens.xml,
 * version 34.0.0), emphasized as its two-segment path. Material Web's token snapshot (v0.192) differs in three of them;
 * Android's own tokens are taken.
 */

/** `m3_sys_motion_easing_emphasized`, a path; built on first use, as a path needs the graphics stack. */
internal val EmphasizedEasing: Easing by lazy {
    PathEasing(
        PathParser()
            .parsePathString("M 0,0 C 0.05, 0, 0.133333, 0.06, 0.166666, 0.4 C 0.208333, 0.82, 0.25, 1, 1, 1")
            .toPath(),
    )
}

/** `m3_sys_motion_easing_emphasized_decelerate`. */
internal val EmphasizedDecelerateEasing: Easing = CubicBezierEasing(0.1f, 0.7f, 0.1f, 1f)

/** `m3_sys_motion_easing_emphasized_accelerate`. */
internal val EmphasizedAccelerateEasing: Easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.2f)

/** `m3_sys_motion_easing_standard`. */
internal val StandardEasing: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/** `m3_sys_motion_easing_standard_decelerate`. */
internal val StandardDecelerateEasing: Easing = CubicBezierEasing(0f, 0f, 0f, 1f)

/** `m3_sys_motion_easing_standard_accelerate`. */
internal val StandardAccelerateEasing: Easing = CubicBezierEasing(0.3f, 0f, 1f, 1f)

/**
 * An illustration's fade (ADR 0046): [easing], one of the tokens above, over the [durationMillis] after [delayMillis]
 * its motion spec gives. Both follow the animator duration scale.
 */
internal fun illustrationTween(
    durationMillis: Int,
    delayMillis: Int,
    easing: Easing,
): FiniteAnimationSpec<Float> = tween(durationMillis, delayMillis, easing)

/**
 * An illustration loop's clock (ADR 0046): time itself over [durationMillis], linear, so each track eases its own
 * keyframes within it; it follows the animator duration scale.
 */
internal fun illustrationClock(durationMillis: Int): FiniteAnimationSpec<Float> =
    tween(durationMillis, easing = LinearEasing)
