package dev.kyralabs.pingogram.core.ui.theme

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.IntOffset

/**
 * The one page-transition system (stage 4.0 architecture, stage 4.1b
 * parameters).
 *
 * A page is one opaque layer (its root paints the aurora background, so
 * background and foreground are the same layer) and the only things that
 * move are horizontal offsets, all read off one progress:
 *
 * - push: the new page slides in from the end edge over the old page,
 *   which parallaxes a quarter width towards the start edge under a
 *   dimming scrim (iOS's depth cue), so the two layers separate instead
 *   of one flat sheet replacing another;
 * - pop: the page slides back out to the end edge, the page below
 *   returning from its parallax offset as the dim lifts;
 * - predictive back seeks the same slide-out with the finger — cover,
 *   parallax, dim, leading-edge shadow and the bottom bar all read the
 *   one progress, so the gesture and the button travel the same path;
 * - tabs and graph swaps are instant opaque switches (the bottom-bar
 *   indicator carries that motion), never a crossfade.
 *
 * No fade and no scale anywhere in a page transition (the sisters'
 * review, stage 4.1b: whole-page fade and scale read cheap and blur
 * text; depth comes from parallax + dim + the entering page's
 * leading-edge shadow, corners stay square except while a predictive
 * back gesture seeks).
 *
 * Stage 4.0 ran this at 260 ms LinearEasing with the old page frozen;
 * on device that read mechanical and cheap. Stage 4.1b takes the
 * parameters GPT/Gemini/DeepSeek converged on: one iOS-family ease-out
 * curve, push a little longer than pop, the same curve both ways
 * (never mirrored — a mirrored curve is what made the spring era feel
 * like it raced then crawled), old page parallaxed and dimmed.
 * Springs stay for press, the bottom-bar indicator, toolbars and
 * small popups.
 */

/** Push duration: long enough for the soft ends, short of waiting. */
const val PAGE_PUSH_MS = 320

/** Pop duration: the same curve, a touch quicker — leaving is not arriving. */
const val PAGE_POP_MS = 280

/** How far the page below parallaxes while covered, as a fraction of its width. */
const val PAGE_PARALLAX_FRACTION = 0.25f

/** The dimming scrim's alpha over the page below once fully covered. */
const val PAGE_DIM_ALPHA = 0.10f

/**
 * The one page curve: CubicBezier(0.32, 0.72, 0, 1), iOS's family —
 * decisive start, long gentle settle, no overshoot, identical in both
 * directions so an interrupted transition reverses along its own path.
 */
val pageEasing: Easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

/** The push slide's spec (new page in, old page parallaxing away). */
val pagePushSlideSpec: FiniteAnimationSpec<IntOffset>
    get() = tween(durationMillis = PAGE_PUSH_MS, easing = pageEasing)

/** The pop slide's spec (page out, page below returning). */
val pagePopSlideSpec: FiniteAnimationSpec<IntOffset>
    get() = tween(durationMillis = PAGE_POP_MS, easing = pageEasing)

/** The push clock for a progress value (the chat cover, the bottom bar hiding). */
val pagePushProgressSpec: FiniteAnimationSpec<Float>
    get() = tween(durationMillis = PAGE_PUSH_MS, easing = pageEasing)

/** The pop clock for a progress value (the cover leaving, the bottom bar returning). */
val pagePopProgressSpec: FiniteAnimationSpec<Float>
    get() = tween(durationMillis = PAGE_POP_MS, easing = pageEasing)

/**
 * A selection toolbar rising into the bottom bar's place: a local,
 * interruptible micro-interaction, so a spring is right here (the
 * sisters' 0.82/380) even though pages never spring.
 */
val toolbarSlideSpec: FiniteAnimationSpec<IntOffset>
    get() = spring(dampingRatio = 0.82f, stiffness = 380f)

/** A pushed page comes in: full-width slide from the end edge, opaque, no fade. */
fun AnimatedContentTransitionScope<*>.pageEnter(): EnterTransition =
    slideIntoContainer(
        towards = SlideDirection.Start,
        animationSpec = pagePushSlideSpec,
        initialOffset = { fullOffset -> fullOffset },
    )

/**
 * The page below a pushed page: it parallaxes a quarter width towards
 * the start edge on the push clock, staying composed under the new
 * page. (The dimming scrim and leading-edge shadow need the live
 * progress, which NavHost does not expose; the chat cover, which owns
 * its progress, does all three — see CoveringPanes.)
 */
fun AnimatedContentTransitionScope<*>.pageExit(): ExitTransition =
    slideOutOfContainer(
        towards = SlideDirection.Start,
        animationSpec = pagePushSlideSpec,
        targetOffset = { fullOffset -> -(fullOffset * PAGE_PARALLAX_FRACTION).toInt() },
    )

/** The page a pop returns to: it slides back from its parallax offset on the pop clock. */
fun AnimatedContentTransitionScope<*>.pagePopEnter(): EnterTransition =
    slideIntoContainer(
        towards = SlideDirection.End,
        animationSpec = pagePopSlideSpec,
        initialOffset = { fullOffset -> -(fullOffset * PAGE_PARALLAX_FRACTION).toInt() },
    )

/**
 * A page leaves on Back — button, predictive gesture (seeked by
 * Navigation with the gesture's progress) or an interrupted push:
 * full-width slide out to the end edge, the reverse of [pageEnter]
 * on the pop clock.
 */
fun AnimatedContentTransitionScope<*>.pagePopExit(): ExitTransition =
    slideOutOfContainer(
        towards = SlideDirection.End,
        animationSpec = pagePopSlideSpec,
        targetOffset = { fullOffset -> fullOffset },
    )
