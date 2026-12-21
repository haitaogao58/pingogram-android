package dev.kyralabs.pingogram.core.ui.theme

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.IntOffset

/**
 * Stage 4.0: the one page-transition system, replacing every stage 3.x
 * experiment (centre-band unfold/fold, predictive-back scale+fade,
 * fade-through, shared-axis, full-screen fade — all deleted).
 *
 * A page is one opaque layer (its root paints the aurora background, so
 * background and foreground are the same layer) and the only thing that
 * ever moves is that layer's horizontal offset, at one uniform speed:
 *
 * - push: the new page slides in from the end edge over the old page,
 *   which does not move at all (one thing moves, nothing ghosts —
 *   there is no fade anywhere in a page transition);
 * - pop: the page slides back out to the end edge, revealing the page
 *   below, which was already there, opaque and still;
 * - predictive back seeks the same slide-out with the gesture, so the
 *   finger, the back button and an interrupted transition all travel
 *   the same path at the same speed;
 * - tabs and graph swaps are instant opaque switches (the bottom-bar
 *   indicator carries that motion), never a crossfade.
 *
 * Enter and exit share [PAGE_TRANSITION_MS] so reversing mid-transition
 * never changes speed. Springs are for press, the bottom-bar indicator
 * and small popups only; a full-screen transition is linear, always
 * (owner: 线性！线性！线性！).
 */
const val PAGE_TRANSITION_MS = 260

/** The page slide's spec: uniform speed from the first frame to the last. */
val pageSlideSpec: FiniteAnimationSpec<IntOffset>
    get() = tween(durationMillis = PAGE_TRANSITION_MS, easing = LinearEasing)

/** The same clock for a progress value (the chat cover, the bottom bar). */
val pageProgressSpec: FiniteAnimationSpec<Float>
    get() = tween(durationMillis = PAGE_TRANSITION_MS, easing = LinearEasing)

/** A pushed page comes in: full-width slide from the end edge, opaque, no fade. */
fun AnimatedContentTransitionScope<*>.pageEnter(): EnterTransition =
    slideIntoContainer(
        towards = SlideDirection.Start,
        animationSpec = pageSlideSpec,
        initialOffset = { fullOffset -> fullOffset },
    )

/**
 * The page below a pushed page: it stays exactly as it is until covered.
 * A zero-offset slide on the page clock keeps it composed (and still)
 * for exactly the enter's duration; there is no fade.
 */
fun AnimatedContentTransitionScope<*>.pageExit(): ExitTransition =
    slideOutOfContainer(
        towards = SlideDirection.End,
        animationSpec = pageSlideSpec,
        targetOffset = { 0 },
    )

/** The page a pop returns to: already there, opaque, under the leaving page. */
fun pagePopEnter(): EnterTransition = EnterTransition.None

/**
 * A page leaves on Back — button, predictive gesture (seeked by
 * Navigation with the gesture's progress) or an interrupted push:
 * full-width slide out to the end edge, the reverse of [pageEnter].
 */
fun AnimatedContentTransitionScope<*>.pagePopExit(): ExitTransition =
    slideOutOfContainer(
        towards = SlideDirection.End,
        animationSpec = pageSlideSpec,
        targetOffset = { fullOffset -> fullOffset },
    )
