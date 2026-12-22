package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.TabPosition
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialTab as Tab
import dev.kyralabs.pingogram.core.ui.glass.GlassSampling
import dev.kyralabs.pingogram.core.ui.glass.GlassTint
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.launch

/**
 * Global search's tabs under the field (`docs/DESIGN_SYSTEM.md` §13.4 "Tabs"): a `PrimaryScrollableTabRow` over
 * [pagerState]'s pages, one [SearchFilter] each, across the header's whole width, the first tab starting where the
 * field does ([fieldInset]) and the row scrolling past it. The indicator follows the pager in the layout phase
 * ([indicatorSpan]), so a swipe moves it without recomposing the row; a tap scrolls the pager to the tab on the
 * motion scheme's default spatial spring.
 */
@Composable
internal fun SearchTabRow(
    pagerState: PagerState,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val contentMaxWidth = MaterialTheme.sizes.contentMaxWidth
    val fieldMargin = MaterialTheme.spacing.medium
    BoxWithConstraints(modifier) {
        PrimaryScrollableTabRow(
            selectedTabIndex = pagerState.currentPage,
            containerColor = Color.Transparent,
            edgePadding = fieldInset(maxWidth, contentMaxWidth, fieldMargin),
            // The header block's edge ends the tabs; the divider below it carries the progress indicator.
            divider = {},
            indicator = {
                // Liquid glass (stage 2): the selected tab's label sits in a glass pill that
                // follows the pager in the layout phase, as the underline did.
                Box(
                    modifier =
                        Modifier
                            .tabIndicatorLayout { measurable, constraints, tabs ->
                                // Read here, in the layout phase: the pager's position moves the indicator alone.
                                val span =
                                    indicatorSpan(tabs, pagerState.currentPage, pagerState.currentPageOffsetFraction)
                                val pillWidth = span.width + 28.dp
                                val width = pillWidth.roundToPx()
                                val height = 36.dp.roundToPx().coerceAtMost(constraints.maxHeight)
                                val placeable =
                                    measurable.measure(
                                        constraints.copy(
                                            minWidth = width,
                                            maxWidth = width,
                                            minHeight = height,
                                            maxHeight = height,
                                        ),
                                    )
                                layout(constraints.maxWidth, constraints.maxHeight) {
                                    placeable.placeRelative(
                                        (span.offset - 14.dp).roundToPx(),
                                        (constraints.maxHeight - placeable.height) / 2,
                                    )
                                }
                            }.testTag(SEARCH_TAB_INDICATOR_TEST_TAG)
                            // Fallback, never sampling (stage 5.3): the indicator is drawn over the tab
                            // labels, and a Half lens there displaced and blurred the selected label
                            // away — the first tab read as an empty pill. The tint alone carries it,
                            // as with the folder chips.
                            .chatsGlass(
                                shape = RoundedCornerShape(50),
                                tint = GlassTint.Selected,
                                sampling = GlassSampling.Fallback,
                            ),
                )
            },
        ) {
            SearchFilter.entries.forEach { tab ->
                val selected = pagerState.currentPage == tab.ordinal
                Tab(
                    selected = selected,
                    onClick = { scope.launch { pagerState.animateScrollToPage(tab.ordinal, animationSpec = spatial) } },
                    text = {
                        Text(
                            text = stringResource(tab.label),
                            style = if (selected) typography.titleSmallEmphasized else typography.titleSmall,
                        )
                    },
                    selectedContentColor = colors.primary,
                    unselectedContentColor = colors.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Where the search field starts in a header [width] wide: the field is at most [contentMaxWidth], centred, and
 * [margin] in from its sides.
 */
internal fun fieldInset(
    width: Dp,
    contentMaxWidth: Dp,
    margin: Dp,
): Dp = ((width - contentMaxWidth) / 2).coerceAtLeast(Dp(0f)) + margin

/**
 * The indicator's width and where it starts, from the start of the selected tab's label, as the tab row places it:
 * the [page] in view's label, moving towards its neighbour's by the pager's [offsetFraction] (negative towards the
 * previous one), its width changing on the way.
 */
internal fun indicatorSpan(
    tabs: List<TabPosition>,
    page: Int,
    offsetFraction: Float,
): IndicatorSpan {
    val from = tabs[page]
    val to = tabs[(page + offsetFraction.sign.toInt()).coerceIn(tabs.indices)]
    val progress = abs(offsetFraction)
    val width = lerp(from.contentWidth, to.contentWidth, progress)
    val start = lerp(from.contentStart, to.contentStart, progress)
    // The tab row already places the indicator at the selected tab's label: only the way from there.
    return IndicatorSpan(offset = start - from.contentStart + from.left, width = width)
}

/** The indicator's [width], [offset] from where the tab row places it. */
internal data class IndicatorSpan(
    val offset: Dp,
    val width: Dp,
)

/** Where the tab's label starts: centred in the tab. */
private val TabPosition.contentStart: Dp get() = left + (width - contentWidth) / 2

internal const val SEARCH_TAB_INDICATOR_TEST_TAG = "searchTabIndicator"
