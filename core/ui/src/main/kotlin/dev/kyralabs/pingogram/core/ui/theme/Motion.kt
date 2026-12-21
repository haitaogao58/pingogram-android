package dev.kyralabs.pingogram.core.ui.theme

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.PathEasing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import androidx.navigation.compose.currentBackStackEntryAsState
import dev.kyralabs.pingogram.core.ui.glass.GlassSprings
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * How far content travels in a Material shared axis transition (`docs/DESIGN_SYSTEM.md` §5): it slides this distance
 * while it fades, on a `MaterialTheme.motionScheme` spatial spring.
 */
val SharedAxisDistance: Dp = 30.dp

/**
 * The one page-transition clock (owner direction: 线性, 整页一体, 背景前景同层同速, 返回原路逆向).
 * Every whole-page move — centre-band unfold/fold, the conversation cover, the floating bar sliding
 * with a pushed page, a search keyboard waiting its turn — reads its duration from here, so no
 * element on screen runs a second clock against the page. Small in-place pops and presses keep
 * their elastic glass springs ([GlassSprings]); they are not page moves and never run against one
 * (the bar's tabs, for instance, only animate while no page is moving).
 */
object PageMotion {
    /** A pushed page unfolds from the centre over this long, at one uniform speed. */
    const val ENTER_MS = GlassSprings.NAV_ENTER_MS

    /** Back folds it into the centre over this long, the same uniform speed in reverse. */
    const val EXIT_MS = GlassSprings.NAV_EXIT_MS

    /** How long a sheet's opaque backing ([PageTransition]) materialises back to glass after a page lands. */
    const val BACKING_FADE_MS = 180

    /** The longest the conversation cover waits for its first composition before unfolding anyway. */
    const val GATE_TIMEOUT_MS = 500L

    /** [ENTER_MS] as a spec: linear, no easing, no scale, nothing else moving. */
    fun <T> enterSpec(): FiniteAnimationSpec<T> = tween(durationMillis = ENTER_MS, easing = LinearEasing)

    /** [EXIT_MS] as a spec, [enterSpec] in reverse. */
    fun <T> exitSpec(): FiniteAnimationSpec<T> = tween(durationMillis = EXIT_MS, easing = LinearEasing)
}

/**
 * The floating bar tabs' one spring, for any value type: [GlassSprings.slide]'s parameters
 * (its damping follows the user's Q弹 slider), typed for colours as well as floats so the
 * indicator, icon and label colour all run the same clock.
 */
fun <T> glassSlideSpec(): FiniteAnimationSpec<T> =
    spring(dampingRatio = GlassSprings.slideDamping, stiffness = 340f)

/**
 * This spec shortened to the [fraction] of its travel that is left, so an interrupted or
 * gesture-released page move keeps the same uniform speed instead of crawling the remaining
 * distance over the full duration (returning early felt unresponsive: the tail ran up to ten
 * times too slow). Only tweens scale — a spring already answers to the distance left, and a
 * snap stays a snap.
 */
fun AnimationSpec<Float>.scaledToDistance(fraction: Float): AnimationSpec<Float> =
    when (this) {
        is TweenSpec ->
            tween(
                durationMillis = (durationMillis * fraction.coerceIn(0f, 1f)).roundToInt().coerceAtLeast(1),
                easing = easing,
            )

        else -> this
    }

/**
 * One whole-page move as a single progress source (stage 3.9 round 2, the unified
 * Transition Session): [progress] is how far the page above has come in — 0 while the
 * page below (a tab) shows alone, 1 once the page above covers it — and everything
 * that moves with the page is a plain lerp of it, with no easing of its own: the
 * centre band's clip and scale, the floating bar's slide and alpha
 * ([PageTransition.barPosition]), the sheets' opaque backing and the touch barrier
 * (both keyed on [moving] through [PageTransition.active]), and the tab indicator's
 * freeze. A back gesture seeks the same [progress], so the bar follows the finger
 * exactly as the band does, and committing or cancelling continues from where the
 * finger left it at the same uniform speed.
 *
 * Two kinds of session share this shape. The conversation cover owns its progress
 * outright (`CoveringPanesState`), so its band, scale and the bar read literally the
 * same value. A `NavHost` page's band is animated inside `AnimatedContent`, whose
 * progress the public API does not expose (the transition scope offers only the
 * initial and target entries, and `EnterTransition`/`ExitTransition` cannot be
 * implemented outside the animation library), so its session runs the identical
 * linear spec from the same frame the entry changes: the bar, backing and barrier
 * read the session, the band runs the same clock beside it. Main thread only, like
 * the navigation it follows.
 */
@Stable
class PageTransitionSession internal constructor(
    /** Whether this move slides the floating navigation bar out and back with it. */
    val drivesBar: Boolean,
    initialProgress: Float = 0f,
    private val externalProgress: (() -> Float)? = null,
    private val externalMoving: (() -> Boolean)? = null,
    private val externalCountsForBar: (() -> Boolean)? = null,
) {
    private val animatable = Animatable(initialProgress)
    private var animating by mutableStateOf(false)

    /** How far in the page above is: 0 out, 1 in. Read in the draw phase. */
    val progress: Float get() = externalProgress?.invoke() ?: animatable.value

    /** The page is unfolding, folding, or being seeked by a back gesture. */
    val moving: Boolean get() = externalMoving?.invoke() ?: animating

    /**
     * Whether the bar currently answers to this session. A session that lives as long
     * as its host (the cover's) only counts while its page is on screen or moving, so
     * the bar's other reasons to step aside (selection mode) keep their own clock.
     */
    internal val countsForBar: Boolean get() = drivesBar && (externalCountsForBar?.invoke() ?: true)

    /**
     * Runs a `NavHost` move's session from [from] to [to] over [durationMs], linear.
     * Page-to-page moves keep [progress] at 1 (the bar is already out and stays out)
     * and only hold [moving] for the band's duration, so the backing and barrier
     * span exactly the move. Cancellation (a newer navigation) ends it at once.
     */
    internal suspend fun run(
        from: Float,
        to: Float,
        durationMs: Int,
    ) {
        animating = true
        try {
            animatable.snapTo(from)
            if (from == to) {
                delay(durationMs.toLong())
            } else {
                animatable.animateTo(to, tween(durationMillis = durationMs, easing = LinearEasing))
            }
        } finally {
            animating = false
        }
    }
}

/**
 * The live [PageTransitionSession]s, plus counted holds for moves that have no
 * session of their own (docked search). While any session is [PageTransitionSession.moving]
 * or a hold is taken, content sheets paint an opaque backing: the sheets are
 * translucent glass over the aurora, so a page unfolding over another would otherwise
 * show the page below through its sheet — the double-exposure ghost in the owner's
 * recordings. The backing makes the moving band one opaque layer (background and
 * foreground together), then materialises back to glass once the page has landed and
 * nothing is below it to ghost. Main thread only.
 */
object PageTransition {
    private var holders by mutableIntStateOf(0)
    private val sessions = mutableStateListOf<PageTransitionSession>()

    /** A page is unfolding, folding, or being seeked by a back gesture. */
    val active: Boolean get() = holders > 0 || sessions.any { it.moving }

    /** A page move began; pair with [end], in a `finally`, so a cancelled move never leaves sheets opaque. */
    fun begin() {
        holders++
    }

    /** A page move ended (or was cancelled). */
    fun end() {
        if (holders > 0) holders--
    }

    /** [session] joins the live moves; pair with [unregister] when its host leaves or its move ends. */
    fun register(session: PageTransitionSession) {
        if (session !in sessions) sessions += session
    }

    /** [session] leaves the live moves. */
    fun unregister(session: PageTransitionSession) {
        sessions -= session
    }

    /** Whether some live session currently drives the floating bar (structure only, never progress). */
    val hasBarSession: Boolean get() = sessions.any { it.countsForBar }

    /**
     * Where the floating bar stands under the live sessions: 1 in place, 0 slid away,
     * `1 - progress` of the furthest-in bar-driving session, so nested moves (a page
     * pushed over the conversation cover) never bring it back early. Null while no
     * session drives it, when the bar answers to its own visibility clock (selection
     * mode, a settings detail pane). Read in the draw phase.
     */
    fun barPosition(): Float? =
        sessions
            .filter { it.countsForBar }
            .maxOfOrNull { it.progress }
            ?.let { 1f - it.coerceIn(0f, 1f) }

    /**
     * The IME bottom inset as it stood when the current move began, frozen for the
     * move's length: the keyboard hiding or rising on its own clock must not relayout
     * the moving page or drift the band's centre. Kept current while no page moves
     * ([rememberPageTransitioning] feeds it); a page that lays out against the IME
     * reads this instead of the live inset while [active].
     */
    var frozenImeBottom by mutableIntStateOf(0)
        private set

    internal fun noteImeBottom(bottom: Int) {
        if (!active) frozenImeBottom = bottom
    }
}

/**
 * Follows [navController] and runs a [PageTransitionSession] for each move between pages
 * ([isPage] says which destinations are pages that unfold/fold; tab-to-tab switches are instant
 * and run nothing), returning whether such a move is running so the host can raise a
 * [PageTransitionBarrier]. The session's progress runs the band's own linear spec — in over
 * [PageMotion.ENTER_MS], back over [PageMotion.EXIT_MS], page-to-page by whether the back stack
 * grew or shrank — starting the frame the entry changes, which is the frame `AnimatedContent`
 * starts the band. With [drivesBar] the floating bar slides as `1 - progress` of the same
 * session. A new move interrupts the old session rather than stacking durations. It also keeps
 * [PageTransition.frozenImeBottom] current while no page moves.
 */
@Composable
fun rememberPageTransitioning(
    navController: NavController,
    drivesBar: Boolean = false,
    isPage: (NavDestination?) -> Boolean,
): Boolean {
    val entry by navController.currentBackStackEntryAsState()
    val previous = remember { PreviousEntry() }
    var active by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val ime = WindowInsets.ime
    LaunchedEffect(density, ime) {
        snapshotFlow { ime.getBottom(density) }.collect { PageTransition.noteImeBottom(it) }
    }
    LaunchedEffect(entry) {
        val current = entry ?: return@LaunchedEffect
        val previousId = previous.id
        val previousDestination = previous.destination
        val previousStackSize = previous.stackSize
        val stackSize = navController.currentBackStack.value.size
        previous.id = current.id
        previous.destination = current.destination
        previous.stackSize = stackSize
        if (previousId == null || previousId == current.id) return@LaunchedEffect
        val wasPage = isPage(previousDestination)
        val isPageNow = isPage(current.destination)
        if (!wasPage && !isPageNow) return@LaunchedEffect
        val durationMs =
            when {
                isPageNow && !wasPage -> PageMotion.ENTER_MS
                wasPage && !isPageNow -> PageMotion.EXIT_MS
                stackSize < previousStackSize -> PageMotion.EXIT_MS
                else -> PageMotion.ENTER_MS
            }
        val session =
            PageTransitionSession(
                drivesBar = drivesBar,
                initialProgress = if (wasPage) 1f else 0f,
            )
        PageTransition.register(session)
        active = true
        try {
            session.run(
                from = if (wasPage) 1f else 0f,
                to = if (isPageNow) 1f else 0f,
                durationMs = durationMs,
            )
        } finally {
            PageTransition.unregister(session)
            active = false
        }
    }
    return active
}

/** The entry [rememberPageTransitioning] last saw, kept outside composition. */
private class PreviousEntry {
    var id: String? = null
    var destination: NavDestination? = null
    var stackSize: Int = 0
}

/**
 * While [active], takes every touch over the pages below it: during a page move the entering and
 * leaving pages are both composed, and without this both stay touchable — the page below outside
 * the band, the leaving page inside it — so a second tap can navigate again mid-move. The bar
 * above the host and system back are outside it and stay live; the conversation cover does not
 * use it, as its list must take touches from Back's first frame.
 */
@Composable
fun PageTransitionBarrier(
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    if (!active) return
    Box(
        modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                    }
                }
            },
    )
}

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
    ) + fadeIn(motionScheme.defaultSpatialSpec())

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
    ) + fadeOut(motionScheme.fastSpatialSpec())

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
        // Stage 3.8 (Turrit/official-Telegram lesson): one timing token
        // for every page transition, whole page together, background and
        // foreground in the same layer — no element on its own clock.
        animationSpec = PageMotion.enterSpec(),
        expandFrom = Alignment.CenterVertically,
        clip = true,
    )

/** The outgoing half of [centerExpandEnter]: the screen folds back into the centre band it unfolded from, at the
 * same uniform speed in reverse and with no fade (a fade double-exposes the translucent sheets, stage 3.3). */
fun centerExpandExit(motionScheme: MotionScheme): ExitTransition =
    shrinkVertically(
        animationSpec = PageMotion.exitSpec(),
        shrinkTowards = Alignment.CenterVertically,
        clip = true,
    )

/**
 * A pushed page leaving with a predictive back gesture: the same centre fold as the button
 * ([centerExpandExit]), seeked by the finger, with a slight scale driven by the same progress
 * so the page reads as one floating glass layer lifting off the one below. One p drives clip
 * and scale together; committing the gesture plays the rest at the same uniform speed.
 */
fun predictiveCenterFoldExit(motionScheme: MotionScheme): ExitTransition =
    centerExpandExit(motionScheme) + scaleOut(PageMotion.exitSpec(), targetScale = PREDICTIVE_FOLD_MIN_SCALE)

/**
 * A full-screen page leaving with a predictive back gesture: the button's linear fade
 * ([PageMotion.exitSpec]) seeked by the finger, with the same slight scale the centre fold
 * carries, both lerps of the one seeked progress. It used to shrink on a spatial spring and
 * fade on a delayed effects curve — two clocks, and a different exit from the button's.
 */
fun predictiveFullScreenExit(): ExitTransition =
    fadeOut(PageMotion.exitSpec()) + scaleOut(PageMotion.exitSpec(), targetScale = PREDICTIVE_FOLD_MIN_SCALE)

/** How far a predictive fold scales the page down as its band closes. */
const val PREDICTIVE_FOLD_MIN_SCALE = 0.96f

/**
 * Material's fade-through (§5), between content of the same level (tabs, folders): the incoming content fades in on
 * the [motionScheme]'s default effects spring while it grows from [FADE_THROUGH_INITIAL_SCALE] on its default spatial
 * spring, as the outgoing content leaves with [fadeThroughExit]. Springs cannot be delayed, so the faster exit spring
 * stands in for the spec's sequential timing.
 */
fun fadeThroughEnter(motionScheme: MotionScheme): EnterTransition =
    // One clock: the fade rides the same pop spring as the scale, not a
    // second effects spring that finishes at a different time.
    fadeIn(GlassSprings.pop) +
        // Stage 1.2 Q-elastic (owner direction), stage 2 naturalised and
        // slider-driven: tab/folder switches pop in on the GlassSprings pop
        // spring, not a stiff spatial tween.
        scaleIn(GlassSprings.pop, initialScale = FADE_THROUGH_INITIAL_SCALE)

/**
 * The outgoing half of a fade-through ([fadeThroughEnter]): a fade out on the same pop spring
 * the incoming content rides, so the swap is one clock, not a fast effects spring racing it.
 */
fun fadeThroughExit(motionScheme: MotionScheme): ExitTransition = fadeOut(GlassSprings.pop)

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
