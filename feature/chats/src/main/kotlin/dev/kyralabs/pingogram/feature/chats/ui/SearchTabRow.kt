package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialTab as Tab
import dev.kyralabs.pingogram.core.ui.glass.GlassSampling
import dev.kyralabs.pingogram.core.ui.glass.GlassTint
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import kotlinx.coroutines.launch

/**
 * Global search's tabs under the field (`docs/DESIGN_SYSTEM.md` §13.4 "Tabs"): a `PrimaryScrollableTabRow` over
 * [pagerState]'s pages, one [SearchFilter] each, across the header's whole width, the first tab starting where the
 * field does ([fieldInset]) and the row scrolling past it. The selected tab carries a glass pill background under
 * its label (stage 5.4); a tap scrolls the pager to the tab on the motion scheme's default spatial spring.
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
            // Stage 5.4: no indicator pill. PrimaryScrollableTabRow draws its
            // indicator OVER the tab labels, so whichever tab was selected had
            // its label covered by the pill — selected meant invisible (5.3's
            // Fallback tint still sat on top of the text). The selected pill
            // is now the tab's own background (below), drawn under its label
            // by construction; it steps between tabs instead of sliding.
            indicator = {},
        ) {
            SearchFilter.entries.forEach { tab ->
                val selected = pagerState.currentPage == tab.ordinal
                Tab(
                    selected = selected,
                    onClick = { scope.launch { pagerState.animateScrollToPage(tab.ordinal, animationSpec = spatial) } },
                    modifier =
                        if (selected) {
                            Modifier
                                .padding(horizontal = 6.dp, vertical = 6.dp)
                                .chatsGlass(
                                    shape = RoundedCornerShape(50),
                                    tint = GlassTint.Selected,
                                    sampling = GlassSampling.Fallback,
                                )
                        } else {
                            Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
                        },
                    text = {
                        Text(
                            text = stringResource(tab.label),
                            style = if (selected) typography.titleSmallEmphasized else typography.titleSmall,
                            // Explicit, high contrast in both states: never
                            // white or transparent on the pale glass pill.
                            color = if (selected) colors.onSurface else colors.onSurfaceVariant,
                        )
                    },
                    selectedContentColor = colors.onSurface,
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
