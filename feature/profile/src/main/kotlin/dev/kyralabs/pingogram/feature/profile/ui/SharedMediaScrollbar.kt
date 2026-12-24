package dev.kyralabs.pingogram.feature.profile.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.glass.GlassSampling
import dev.kyralabs.pingogram.core.ui.glass.GlassTint
import dev.kyralabs.pingogram.core.ui.glass.canonicalGlass
import dev.kyralabs.pingogram.feature.profile.R
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * The shared media's fast-scroll bar (stage 8.2), overlaid at the right edge of the page grid that holds the media:
 * a liquid-glass track and thumb ([canonicalGlass], thin tint, true refraction, no outline) showing where the grid
 * is, faint at rest and full while the grid scrolls or the thumb is dragged. Dragging (or tapping) the bar jumps
 * the grid to that share of the whole tab — TDLib's [SharedMediaContent.Items.totalCount] counts the unloaded
 * pages too, so the thumb stays honest while they load — and holding it at the bottom keeps asking for the next
 * page ([SharedMediaEvent.LoadMore]) and following it down, so a group with thousands of items is a drag, not a
 * long fling. While dragging, a glass capsule beside the thumb says the date of the first media item in view and
 * how far through the tab that is. Shown only once a tab holds enough items to be worth it.
 */
@Composable
internal fun SharedMediaScrollbar(
    gridState: LazyGridState,
    media: SharedMediaUiState,
    onEvent: (SharedMediaEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val content = media.content as? SharedMediaContent.Items ?: return
    if (content.items.size < MIN_ITEMS) return
    val layout = gridState.layoutInfo
    val total = layout.totalItemsCount
    val visible = layout.visibleItemsInfo.size
    if (total <= visible || visible == 0) return
    // The tab's items close the grid (a loading/error row may follow them), so where they start is known closely
    // enough to scroll within the media alone, not the profile above it. Grid items the tab will hold once every
    // page is in: what is loaded, plus the unloaded remainder TDLib counts.
    val trailing = if (content.more is MoreMedia.Loading || content.more is MoreMedia.Failed) 1 else 0
    val mediaStart = (total - trailing - content.items.size).coerceAtLeast(0)
    val unloaded = ((content.totalCount ?: content.items.size) - content.items.size).coerceAtLeast(0)
    val effectiveItems = content.items.size + unloaded
    val scrollable = (effectiveItems - visible).coerceAtLeast(1)
    val firstVisible = layout.visibleItemsInfo.firstOrNull()?.index ?: 0
    val restingFraction = ((firstVisible - mediaStart).toFloat() / scrollable).coerceIn(0f, 1f)

    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val fraction = dragFraction ?: restingFraction
    val dragging = dragFraction != null
    val alpha by animateFloatAsState(
        targetValue = if (dragging || gridState.isScrollInProgress) 1f else RESTING_ALPHA,
        label = "sharedMediaScrollbarAlpha",
    )

    // The hint: the first media item in view, by its message id key, and how far through the tab it sits.
    val indexByMessageId =
        remember(content.items) { content.items.withIndex().associate { (i, item) -> item.messageId to i } }
    val firstMediaIndex =
        layout.visibleItemsInfo.firstNotNullOfOrNull { info -> (info.key as? Long)?.let { indexByMessageId[it] } }
    val hintPercent =
        if (firstMediaIndex != null) {
            val tabTotal = maxOf(content.totalCount ?: content.items.size, content.items.size, 1)
            (firstMediaIndex * 100 / tabTotal).coerceIn(0, 100)
        } else {
            (fraction * 100).roundToInt().coerceIn(0, 100)
        }
    val hintDate = firstMediaIndex?.let { content.items[it].date }

    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    var scrollJob by remember { mutableStateOf<Job?>(null) }
    // The gesture detector must not restart mid-drag as pages land, so it reads the latest geometry through these.
    val latestTotal by rememberUpdatedState(total)
    val latestScrollable by rememberUpdatedState(scrollable)
    val latestMediaStart by rememberUpdatedState(mediaStart)
    val latestOnEvent by rememberUpdatedState(onEvent)

    // Holding the thumb at the bottom dives: ask for the next page and follow it as it lands.
    val atBottom = dragging && fraction >= BOTTOM_FRACTION
    LaunchedEffect(atBottom, content.more) {
        if (!atBottom || content.more != MoreMedia.Available) return@LaunchedEffect
        while (true) {
            latestOnEvent(SharedMediaEvent.LoadMore)
            delay(BOTTOM_LOAD_INTERVAL_MS)
            gridState.scrollToItem((latestTotal - 1).coerceAtLeast(0))
        }
    }

    BoxWithConstraints(modifier.fillMaxHeight().width(TOUCH_WIDTH)) {
        val density = LocalDensity.current
        val trackHeightPx = with(density) { maxHeight.toPx() }
        val thumbHeight =
            (maxHeight * (visible.toFloat() / effectiveItems).coerceIn(MIN_THUMB_SHARE, MAX_THUMB_SHARE))
                .coerceAtLeast(MIN_THUMB_HEIGHT)
        val thumbHeightPx = with(density) { thumbHeight.toPx() }
        val latestThumbPx by rememberUpdatedState(thumbHeightPx)
        val latestTrackPx by rememberUpdatedState(trackHeightPx)
        val thumbOffset = with(density) { (fraction * (trackHeightPx - thumbHeightPx)).coerceAtLeast(0f).toDp() }
        val description = stringResource(R.string.profile_media_scrollbar)

        Box(
            Modifier
                .fillMaxHeight()
                .width(TOUCH_WIDTH)
                .graphicsLayer { this.alpha = alpha }
                .semantics { contentDescription = description }
                .pointerInput(gridState) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        fun jumpTo(y: Float) {
                            val travel = (latestTrackPx - latestThumbPx).coerceAtLeast(1f)
                            val target = ((y - latestThumbPx / 2) / travel).coerceIn(0f, 1f)
                            dragFraction = target
                            val index =
                                (latestMediaStart + (target * latestScrollable).roundToInt())
                                    .coerceIn(0, (latestTotal - 1).coerceAtLeast(0))
                            scrollJob?.cancel()
                            scrollJob = scope.launch { gridState.scrollToItem(index) }
                            if (target >= BOTTOM_FRACTION) latestOnEvent(SharedMediaEvent.LoadMore)
                        }
                        jumpTo(down.position.y)
                        down.consume()
                        while (true) {
                            val change =
                                awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            jumpTo(change.position.y)
                            change.consume()
                        }
                        dragFraction = null
                    }
                },
            contentAlignment = Alignment.TopCenter,
        ) {
            // The glass track, centred in the touch strip.
            Box(
                Modifier
                    .fillMaxHeight()
                    .width(TRACK_WIDTH)
                    .canonicalGlass(
                        shape = RoundedCornerShape(50),
                        tint = GlassTint.Surface,
                        sampling = GlassSampling.Half,
                    ),
            )
            // The glass thumb.
            Box(
                Modifier
                    .offset(y = thumbOffset)
                    .width(THUMB_WIDTH)
                    .height(thumbHeight)
                    .canonicalGlass(
                        shape = RoundedCornerShape(50),
                        tint = GlassTint.SelectedStrong,
                        sampling = GlassSampling.Half,
                    ),
            )
        }
        if (dragging) {
            // The position capsule, left of the thumb: the date in view and the share of the tab.
            Box(
                Modifier
                    .offset(
                        x = -(HINT_WIDTH + HINT_GAP),
                        y = (thumbOffset + thumbHeight / 2 - HINT_HEIGHT / 2).coerceAtLeast(0.dp),
                    )
                    .width(HINT_WIDTH)
                    .height(HINT_HEIGHT)
                    .canonicalGlass(
                        shape = RoundedCornerShape(50),
                        tint = GlassTint.Menu,
                        sampling = GlassSampling.Fallback,
                    )
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (hintDate != null) "$hintDate · $hintPercent%" else "$hintPercent%",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** The date a tab item shows, whichever kind it is. */
private val SharedMediaItem.date: String
    get() =
        when (this) {
            is SharedMediaItem.Media -> date
            is SharedMediaItem.File -> date
            is SharedMediaItem.Link -> date
        }

/** Items a tab must hold before the bar is worth showing: about a page. */
private const val MIN_ITEMS = 24

/** How faint the bar is at rest; scrolling or dragging brings it to full. */
private const val RESTING_ALPHA = 0.35f

/** Dragging this far down counts as the bottom: the next page is asked for and followed. */
private const val BOTTOM_FRACTION = 0.98f

/** How often holding the bottom re-asks for a page and follows it down. */
private const val BOTTOM_LOAD_INTERVAL_MS = 350L

/** The thumb's smallest and largest share of the track. */
private const val MIN_THUMB_SHARE = 0.04f
private const val MAX_THUMB_SHARE = 0.5f

private val TOUCH_WIDTH = 28.dp
private val TRACK_WIDTH = 6.dp
private val THUMB_WIDTH = 12.dp
private val MIN_THUMB_HEIGHT = 36.dp
private val HINT_WIDTH = 104.dp
private val HINT_HEIGHT = 32.dp
private val HINT_GAP = 8.dp
