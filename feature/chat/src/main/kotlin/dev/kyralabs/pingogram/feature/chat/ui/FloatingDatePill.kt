package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.ui.glass.GlassCanonical

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialIconButton as IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.IntState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.preview.PingogramVariantPreviews
import dev.kyralabs.pingogram.core.ui.text.resolve
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.R
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * How long the date pill and its search button stay after the list stops (owner decision 2026-12-04): long enough to
 * reach the button once the thumb that scrolled lets go, short enough not to sit over the messages being read.
 */
private const val FLOATING_DATE_LINGER_MILLIS = 1_500L

/**
 * The date of the topmost entry in a pill, a small gap below the top bars ([top] pixels down), shown while the list
 * scrolls and for a moment after, with a search button after it ([onSearch], where search can open) that shows and
 * hides with it (`docs/DESIGN_SYSTEM.md` §13.5 "Floating date pill"). The pill stays centred; the button sits a gap
 * after its end, mirrored right to left. Both compose again only when the date or whether they show changes, not with
 * every scrolled frame; their alpha and the button's scale are read in the draw phase, and nothing is composed while
 * they are hidden.
 */
@Composable
internal fun FloatingDatePill(
    items: ImmutableList<ChatItem>,
    listState: LazyListState,
    top: IntState,
    modifier: Modifier = Modifier,
    onSearch: (() -> Unit)? = null,
) {
    val currentItems by rememberUpdatedState(items)
    val date by remember(listState) {
        derivedStateOf {
            val entries = currentItems
            listState.layoutInfo.visibleItemsInfo
                .lastOrNull { it.index < entries.size }
                ?.let { entries[it.index].date }
        }
    }
    val searchInteraction = remember { MutableInteractionSource() }
    val shown by rememberFloatingDatePillShown(listState, searchInteraction)
    val motion = MaterialTheme.motionScheme
    val alpha = animateFloatAsState(if (shown) 1f else 0f, motion.defaultEffectsSpec(), label = "datePill")
    val scale = animateFloatAsState(if (shown) 1f else 0f, motion.fastSpatialSpec(), label = "datePillSearch")
    // Composed only while it shows and fades out, not at alpha 0 between scrolls (docs/PERFORMANCE.md, "Overdraw").
    val composed by remember { derivedStateOf { shown || alpha.value > 0f } }
    val text = date?.resolve()
    if (!composed || text == null) return
    FloatingDatePillLayout(
        gap = MaterialTheme.spacing.small,
        searchSize = IconButtonDefaults.extraSmallContainerSize().width,
        modifier =
            modifier
                .offset { IntOffset(0, top.intValue) }
                .padding(top = MaterialTheme.spacing.small),
    ) {
        DatePill(text, Modifier.graphicsLayer { this.alpha = alpha.value }, floating = true)
        if (onSearch != null) {
            FloatingDatePillSearch(
                onSearch = onSearch,
                interactionSource = searchInteraction,
                modifier =
                    Modifier.graphicsLayer {
                        this.alpha = alpha.value
                        scaleX = scale.value
                        scaleY = scale.value
                    },
            )
        }
    }
}

/**
 * Whether the pill shows: while the list scrolls, for [FLOATING_DATE_LINGER_MILLIS] after it stops, and as long as
 * the search button is held. Follows the list's scrolling as it changes, without polling.
 */
@Composable
private fun rememberFloatingDatePillShown(
    listState: LazyListState,
    searchInteraction: InteractionSource,
): State<Boolean> {
    val pressed by searchInteraction.collectIsPressedAsState()
    var scrolledLately by remember(listState) { mutableStateOf(false) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collectLatest { scrolling ->
            if (scrolling) {
                scrolledLately = true
            } else {
                delay(FLOATING_DATE_LINGER_MILLIS)
                scrolledLately = false
            }
        }
    }
    return remember(listState) { derivedStateOf { scrolledLately || pressed } }
}

/** "Search in chat": a round, extra small filled tonal icon button whose shape morphs while pressed. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FloatingDatePillSearch(
    onSearch: () -> Unit,
    interactionSource: MutableInteractionSource,
    modifier: Modifier = Modifier,
) {
    // Liquid glass (stage 2): a small glass circle beside the date pill, the plain icon button
    // over it keeping the pill's interaction source (the pill stays while the button is held).
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(IconButtonDefaults.extraSmallContainerSize())
                .chatGlass(
                    shape = CircleShape,
                    tint = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = GlassCanonical.SELECTED_TINT_ALPHA),
                    // Small floating circle: real refraction, compact.
                    sampleBackdrop = true,
                    compactSample = true,
                ),
        )
        IconButton(
            onClick = onSearch,
            modifier = Modifier.size(IconButtonDefaults.extraSmallContainerSize()),
            shapes = IconButtonDefaults.shapes(),
            interactionSource = interactionSource,
        ) {
            Icon(
                painter = painterResource(UiR.drawable.ic_search),
                contentDescription = stringResource(R.string.search_open),
                modifier = Modifier.size(IconButtonDefaults.extraSmallIconSize),
            )
        }
    }
}

/**
 * The pill centred in the width it is given, the search button, if any, [gap] after the pill's end, both centred on
 * the pill's height. The button's touch target, wider than the [searchSize] it shows, overlaps the gap rather than
 * widening it, and stands out of the row's height rather than moving the pill down. Right to left, it is mirrored.
 */
@Composable
private fun FloatingDatePillLayout(
    gap: Dp,
    searchSize: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Layout(content, modifier) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val pill = measurables[0].measure(loose)
        val search = measurables.getOrNull(1)?.measure(loose)
        val visible = searchSize.roundToPx()
        val height = maxOf(pill.height, minOf(search?.height ?: 0, visible))
        val width = constraints.maxWidth
        layout(width, height) {
            val pillX = (width - pill.width) / 2
            pill.placeRelative(pillX, (height - pill.height) / 2)
            search?.placeRelative(
                x = pillX + pill.width + gap.roundToPx() - (search.width - visible) / 2,
                y = (height - search.height) / 2,
            )
        }
    }
}

/** The pill and its button as they show while the list scrolls; the screen's goldens show them over the messages. */
@PingogramPreviews
@PingogramVariantPreviews
@Composable
private fun FloatingDatePillPreview() {
    PingogramPreview {
        FloatingDatePillLayout(
            gap = MaterialTheme.spacing.small,
            searchSize = IconButtonDefaults.extraSmallContainerSize().width,
            modifier = Modifier.padding(vertical = MaterialTheme.spacing.large),
        ) {
            DatePill("Monday, March 17", floating = true)
            FloatingDatePillSearch(onSearch = {}, interactionSource = remember { MutableInteractionSource() })
        }
    }
}
