package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.component.windowMargin
import dev.kyralabs.pingogram.core.ui.glass.GlassIconButton
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chats.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The pull-down expansion under the Chats header (stage 1.1, owner direction 2026-12-21):
 * at rest the header is the small title; pulling the list down at its top expands it to
 * the large title and, at the same time, reveals two icon-only liquid-glass shortcuts —
 * Downloads and Bookmarks (Saved Messages) — in the space the pull creates. Scrolling up
 *收回 both. Released past [LATCH_FRACTION] it stays open so the buttons can be tapped,
 * released before that it springs shut.
 *
 * Damping: the stage 1 version let Material's enterAlways behavior expand the title from
 * the pull left over after the list's overscroll, which felt damped. This connection sits
 * outermost and consumes the pull in onPreScroll — before the list or its overscroll
 * effect sees it — driving the title's heightOffset and the reveal row from the same
 * 1:1 finger movement ([onFraction]).
 */
@Stable
internal class PullRevealState(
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
                    animationSpec = spring(dampingRatio = 0.55f, stiffness = 300f),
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
internal val PullRevealHeight = 0.dp

/**
 * [PullRevealState] for this composition: [titleRangePx] is the header's collapse range
 * (read at scroll time, once the bar has measured), [canReveal] whether the list is at
 * its top, and [onFraction] syncs the header's heightOffset to the pull.
 */
@Composable
internal fun rememberPullRevealState(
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
 * The reveal row itself: Downloads and Bookmarks as icon-only liquid-glass circles the
 * same size as the header's search/pencil buttons (40 dp), named for screen readers.
 * Its height and alpha follow [state]'s fraction; while mostly shut it is out of the
 * semantics tree and its buttons do not take touches.
 */
@Composable
internal fun PullRevealRow(
    state: PullRevealState,
    onOpenDownloads: () -> Unit,
    onOpenBookmarks: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val fraction = state.fraction
    if (fraction <= 0f) return
    val spacing = MaterialTheme.spacing
    val tint = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
    Box(
        modifier
            .fillMaxWidth()
            .height(44.dp)
            .alpha(fraction)
            // Q-elastic pop-in as the title morphs large (stage 1.2).
            .graphicsLayer {
                val scale = 0.6f + 0.4f * fraction
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(1f, 1f)
            }
            .then(if (fraction < 0.9f) Modifier.clearAndSetSemantics {} else Modifier),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Row(
            modifier =
                Modifier
                    .widthIn(max = MaterialTheme.sizes.contentMaxWidth)
                    .fillMaxWidth()
                    .padding(horizontal = windowMargin())
                    .padding(bottom = spacing.small),
            // Same line as the expanded header's subtitle, at its end.
            horizontalArrangement = Arrangement.spacedBy(spacing.small, Alignment.End),
        ) {
            val downloadsLabel = stringResource(R.string.chat_list_pull_downloads)
            GlassIconButton(
                onClick = {
                    state.close()
                    onOpenDownloads()
                },
                size = 40.dp,
                tint = tint,
                modifier = Modifier.semantics { contentDescription = downloadsLabel },
            ) {
                Icon(
                    painter = painterResource(UiR.drawable.ic_download),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
            val bookmarksLabel = stringResource(R.string.chat_list_pull_bookmarks)
            GlassIconButton(
                onClick = {
                    state.close()
                    onOpenBookmarks?.invoke()
                },
                enabled = onOpenBookmarks != null,
                size = 40.dp,
                tint = tint,
                modifier = Modifier.semantics { contentDescription = bookmarksLabel },
            ) {
                Icon(
                    painter = painterResource(UiR.drawable.ic_bookmark_filled),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
