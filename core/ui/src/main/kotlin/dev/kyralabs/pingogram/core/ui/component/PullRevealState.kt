package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.animation.core.animate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.glass.GlassSprings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Pull-down header expansion shared by tab screens (Chats stage 1.1, Contacts
 * stage 3): at rest the small title; pulling down at the list top expands the
 * same title large 1:1 with the finger and reveals shortcuts. Released past
 * the latch fraction it stays open, otherwise springs shut (Q弹 slider).
 */
@Stable
class PullRevealState(
    private val scope: CoroutineScope,
    private val titleRangePx: () -> Float,
    private val revealPxMax: Float,
    private val canReveal: () -> Boolean,
    private val onFraction: (Float) -> Unit,
) {
    /** How far the pull has opened, in pixels, 0..[maxPx]. Read in layout/draw. */
    var revealPx by mutableFloatStateOf(0f)
        private set

    private val maxPx: Float get() = titleRangePx() + revealPxMax

    val fraction: Float get() = if (maxPx > 0f) (revealPx / maxPx).coerceIn(0f, 1f) else 0f

    private var settleJob: Job? = null

    val connection: NestedScrollConnection =
        object : NestedScrollConnection {
            override fun onPreScroll(
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                val dy = available.y
                return when {
                    // Pulling down at the list's top: expand title + reveal, 1:1.
                    dy > 0f && revealPx < maxPx && (canReveal() || revealPx > 0f) -> consume(dy)
                    // Scrolling up while open: close both first, following the finger.
                    dy < 0f && revealPx > 0f -> consume(dy)
                    else -> Offset.Zero
                }
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                settle()
                return if (revealPx > 0f && revealPx < maxPx) available else Velocity.Zero
            }

            override suspend fun onPostFling(
                consumed: Velocity,
                available: Velocity,
            ): Velocity {
                settle()
                return Velocity.Zero
            }
        }

    /** Moves the pull by [dy] (clamped), syncing the title, returning what was consumed. */
    private fun consume(dy: Float): Offset {
        settleJob?.cancel()
        val target = (revealPx + dy).coerceIn(0f, maxPx)
        val used = target - revealPx
        revealPx = target
        onFraction(fraction)
        return Offset(0f, used)
    }

    /** On release: latch open past [LATCH_FRACTION], otherwise spring shut. */
    private fun settle() {
        if (revealPx <= 0f || revealPx >= maxPx) return
        val target = if (fraction >= LATCH_FRACTION) maxPx else 0f
        settleJob?.cancel()
        settleJob =
            scope.launch {
                animate(
                    initialValue = revealPx,
                    targetValue = target,
                    // Stage 2: Q弹强度 slider drives this settle spring too.
                    animationSpec = if (target > 0f) GlassSprings.pop else androidx.compose.animation.core.spring(dampingRatio = 1f, stiffness = 246.74f),
                ) { value, _ ->
                    revealPx = value.coerceIn(0f, maxPx)
                    onFraction(fraction)
                }
            }
    }

    /** Closes at once (a shortcut was tapped, or the folder changed). */
    fun close() {
        settleJob?.cancel()
        revealPx = 0f
        onFraction(0f)
    }

    private companion object {
        const val LATCH_FRACTION = 0.55f
    }
}

/**
 * Extra pull distance beyond the title's own expansion: none (stage 1.2). The
 * shortcuts overlay the expanded header's subtitle row, end-aligned on the same
 * line, so the whole pull is just the title morphing large — much shorter than
 * the stage 1.1 title range plus a separate 52 dp row.
 */
val PullRevealHeight = 0.dp

/**
 * [PullRevealState] for this composition: [titleRangePx] is the header's collapse range
 * (read at scroll time, once the bar has measured), [canReveal] whether the list is at
 * its top, and [onFraction] syncs the header's heightOffset to the pull.
 */
@Composable
fun rememberPullRevealState(
    titleRangePx: () -> Float,
    canReveal: () -> Boolean,
    onFraction: (Float) -> Unit,
): PullRevealState {
    val scope = rememberCoroutineScope()
    val revealPxMax = with(LocalDensity.current) { PullRevealHeight.toPx() }
    val currentTitleRange = rememberUpdatedState(titleRangePx)
    val currentCanReveal = rememberUpdatedState(canReveal)
    val currentOnFraction = rememberUpdatedState(onFraction)
    return remember(scope, revealPxMax) {
        PullRevealState(
            scope = scope,
            titleRangePx = { currentTitleRange.value() },
            revealPxMax = revealPxMax,
            canReveal = { currentCanReveal.value() },
            onFraction = { currentOnFraction.value(it) },
        )
    }
}


/**
 * [innerPadding] with its top held at the collapsed header's height (stage
 * 3.3 pull perf): the Scaffold recomposes its content with a new top padding
 * on every pull frame as the header grows, and a body that takes that padding
 * recomposes and relayouts its whole list with it. Subtracting the reveal
 * distance gives the constant collapsed top (rounded to half a dp so float
 * jitter never changes it), so the returned padding is one remembered
 * instance through the whole pull and the body skips; the body instead
 * offsets its list by the same extra distance in the layout phase, which
 * moves placement only — no remeasure, no viewport resize, no backdrop
 * recording resize.
 */
@Composable
fun rememberCollapsedPadding(
    innerPadding: androidx.compose.foundation.layout.PaddingValues,
    extraPx: () -> Float,
): androidx.compose.foundation.layout.PaddingValues {
    val density = LocalDensity.current
    val layoutDirection = androidx.compose.ui.platform.LocalLayoutDirection.current
    val revealDp = with(density) { extraPx().toDp() }
    val collapsedTop =
        ((innerPadding.calculateTopPadding() - revealDp).value * 2f).let {
            (kotlin.math.round(it) / 2f).dp
        }
    val start = innerPadding.calculateLeftPadding(layoutDirection)
    val end = innerPadding.calculateRightPadding(layoutDirection)
    val bottom = innerPadding.calculateBottomPadding()
    return remember(collapsedTop, start, end, bottom) {
        androidx.compose.foundation.layout.PaddingValues(
            start = start,
            top = collapsedTop,
            end = end,
            bottom = bottom,
        )
    }
}
