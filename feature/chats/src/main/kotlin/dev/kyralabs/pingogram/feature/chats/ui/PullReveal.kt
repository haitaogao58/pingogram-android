package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.component.windowMargin
import dev.kyralabs.pingogram.core.ui.glass.GlassButton
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chats.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The pull-down reveal under the Chats header (stage 1, owner idea 2026-12-21): pulling the
 * chat list down past its top, once the large title is fully expanded, opens a row with two
 * liquid-glass shortcuts — Downloads and Bookmarks (Saved Messages) — in the space the pull
 * creates. The reveal follows the finger 1:1 with no extra damping; released past
 * [LATCH_FRACTION] it stays open so the buttons can be tapped, released before that it springs
 * shut, and scrolling up closes it first, again following the finger. At rest it takes no room.
 *
 * It is a [NestedScrollConnection] placed outside the top bar's scroll behavior: it only
 * consumes a pull while [canReveal] (the list is at its top and the title fully expanded), so
 * the header's own expand/collapse and the list's scrolling are untouched otherwise. The
 * remaining pull after the list reaches its top arrives in [onPostScroll] and feeds the reveal
 * in the same gesture.
 */
@Stable
internal class PullRevealState(
    private val scope: CoroutineScope,
    private val maxPx: Float,
    private val canReveal: () -> Boolean,
) {
    /** How far the reveal is open, in pixels, 0..[maxPx]. Read in layout/draw. */
    var revealPx by mutableFloatStateOf(0f)
        private set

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
                    // Pulling down at the top with the title expanded: open the reveal.
                    dy > 0f && revealPx < maxPx && canReveal() -> consume(dy)
                    // Scrolling up: close the reveal first, following the finger.
                    dy < 0f && revealPx > 0f -> consume(dy)
                    else -> Offset.Zero
                }
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                val dy = available.y
                // The list reached its top mid-pull: the leftover pull opens the reveal.
                return if (dy > 0f && revealPx < maxPx && canReveal()) consume(dy) else Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                settle()
                // A half-open reveal takes the fling so the list does not jump while it settles;
                // fully open or shut, the fling belongs to the list and the header.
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

    /** Moves the reveal by [dy] (clamped), returning what was consumed. */
    private fun consume(dy: Float): Offset {
        settleJob?.cancel()
        val target = (revealPx + dy).coerceIn(0f, maxPx)
        val used = target - revealPx
        revealPx = target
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
                    animationSpec = spring(dampingRatio = 0.85f, stiffness = 420f),
                ) { value, _ -> revealPx = value.coerceIn(0f, maxPx) }
            }
    }

    /** Closes at once (a shortcut was tapped, or the folder changed). */
    fun close() {
        settleJob?.cancel()
        revealPx = 0f
    }

    private companion object {
        const val LATCH_FRACTION = 0.55f
    }
}

/** The reveal row's full height: the buttons plus their bottom room. */
internal val PullRevealHeight = 64.dp

/**
 * [PullRevealState] for this composition: [canReveal] is read by the connection at scroll time,
 * so it always sees the current list and header state.
 */
@Composable
internal fun rememberPullRevealState(canReveal: () -> Boolean): PullRevealState {
    val scope = rememberCoroutineScope()
    val maxPx = with(LocalDensity.current) { PullRevealHeight.toPx() }
    val currentCanReveal = remember { arrayOf(canReveal) }
    currentCanReveal[0] = canReveal
    return remember(scope, maxPx) { PullRevealState(scope, maxPx) { currentCanReveal[0]() } }
}

/**
 * The reveal row itself: Downloads and Bookmarks as liquid-glass buttons, its height and alpha
 * following [state]'s fraction. While mostly shut it is out of the semantics tree and its
 * buttons do not take touches, so it never intercepts the list below the header.
 */
@Composable
internal fun PullRevealRow(
    state: PullRevealState,
    onOpenDownloads: () -> Unit,
    onOpenBookmarks: (() -> Unit)?,
) {
    val fraction = state.fraction
    if (fraction <= 0f) return
    val spacing = MaterialTheme.spacing
    Box(
        Modifier
            .fillMaxWidth()
            .height(PullRevealHeight * fraction)
            .clipToBounds()
            .alpha(fraction)
            .then(if (fraction < 0.9f) Modifier.clearAndSetSemantics {} else Modifier),
        contentAlignment = Alignment.TopCenter,
    ) {
        Row(
            modifier =
                Modifier
                    .widthIn(max = MaterialTheme.sizes.contentMaxWidth)
                    .fillMaxWidth()
                    .padding(horizontal = windowMargin())
                    .padding(bottom = spacing.small),
            horizontalArrangement = Arrangement.spacedBy(spacing.small),
        ) {
            GlassButton(
                onClick = {
                    state.close()
                    onOpenDownloads()
                },
                modifier = Modifier.weight(1f),
                tint = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.30f),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Icon(
                    painter = painterResource(UiR.drawable.ic_download),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = stringResource(R.string.chat_list_pull_downloads),
                    modifier = Modifier.padding(start = spacing.small),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
            GlassButton(
                onClick = {
                    state.close()
                    onOpenBookmarks?.invoke()
                },
                enabled = onOpenBookmarks != null,
                modifier = Modifier.weight(1f),
                tint = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.30f),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Icon(
                    painter = painterResource(UiR.drawable.ic_bookmark_filled),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = stringResource(R.string.chat_list_pull_bookmarks),
                    modifier = Modifier.padding(start = spacing.small),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
    }
}
