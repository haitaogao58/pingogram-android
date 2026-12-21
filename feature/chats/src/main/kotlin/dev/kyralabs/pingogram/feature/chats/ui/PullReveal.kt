package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.animation.core.animate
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import dev.kyralabs.pingogram.core.ui.component.PullRevealState
import dev.kyralabs.pingogram.core.ui.component.windowMargin
import dev.kyralabs.pingogram.core.ui.glass.GlassIconButton
import dev.kyralabs.pingogram.core.ui.glass.GlassSprings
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
    // Stage 3.3 pull perf: the fraction is read only inside the graphics
    // layer below. Composition sees two booleans — shown at all, and mostly
    // open (tappable, in the semantics tree) — so a pull frame recomposes
    // nothing here; before, every fraction change recomposed the row and
    // both glass buttons. The row still leaves the composition at rest, so
    // scrolling the list pays for no extra lens surfaces.
    val shown by remember(state) { derivedStateOf { state.fraction > 0f } }
    if (!shown) return
    val interactive by remember(state) { derivedStateOf { state.fraction >= 0.9f } }
    val spacing = MaterialTheme.spacing
    Box(
        modifier
            .fillMaxWidth()
            .height(44.dp)
            // Q-elastic pop-in as the title morphs large (stage 1.2), alpha
            // and scale from the same fraction in the layer phase.
            .graphicsLayer {
                val fraction = state.fraction
                alpha = fraction
                val scale = 0.6f + 0.4f * fraction
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(1f, 1f)
            }
            .then(if (!interactive) Modifier.clearAndSetSemantics {} else Modifier),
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
                enabled = interactive,
                disabledAlpha = 1f,
                size = 40.dp,
                modifier = Modifier.semantics { contentDescription = downloadsLabel },
                // Pull-reveal shortcut floating over the list: real
                // refraction at compact sampling.
                sampleBackdrop = true,
                compactSample = true,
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
                enabled = interactive && onOpenBookmarks != null,
                disabledAlpha = 1f,
                size = 40.dp,
                modifier = Modifier.semantics { contentDescription = bookmarksLabel },
                sampleBackdrop = true,
                compactSample = true,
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
