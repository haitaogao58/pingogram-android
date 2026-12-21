package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.TopAppBarState
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialTwoRowsTopAppBar as TwoRowsTopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing

/**
 * The large header of a top-level tab (`docs/DESIGN_SYSTEM.md` §3.3, §6 "Chat list top bar", "Contacts list",
 * "Settings rows"; owner decisions 2026-11-06 and 2026-11-07), the one the Chats, Contacts and Settings tabs share:
 * Material's large flexible top bar built from its parts ([TwoRowsTopAppBar]), transparent on the screen's color,
 * which [scrollBehavior] (`exitUntilCollapsedScrollBehavior`) collapses as the content scrolls, in the layout and draw
 * phases.
 *
 * - **Expanded**: the [title] in `displaySmallEmphasized` ([pageTitleStyle], §13.2), and under it
 *   the [subtitle] where there is one (the Chats tab's status line), the bar as tall as both at the current font
 *   scale ([tabHeaderExpandedHeight]), the subtitle's line at least [subtitleMinHeight] tall (the Chats tab's
 *   Catch-up chip).
 * - **Collapsed**: the dense bar's height (`sizes.denseTopAppBar`, §7) with the [title] in `titleLargeEmphasized`; the
 *   [subtitle] gets `expanded = false` to say what it shows there, if anything.
 * - [subtitleExtraHeight] makes the expanded bar taller for what the [subtitle] shows below its line (the Chats tab's
 *   Focus pill).
 * - [navigationIcon] at the start (selection mode's close) and [actions] at the end: 48 dp tonal circles
 *   ([tabHeaderActionSize]), `spacing.small` apart, the last ending on the window margin as the title starts on it.
 *
 * It keeps the window margin ([windowMargin]), so its title lines up with the rows' content on wide windows, and is at
 * most `contentMaxWidth` wide, centred. [title] gets the style of the row it fills; [TabHeaderTitle] is the plain one.
 */
@Composable
fun TabHeader(
    scrollBehavior: TopAppBarScrollBehavior,
    title: @Composable (style: TextStyle) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: (@Composable (expanded: Boolean) -> Unit)? = null,
    subtitleMinHeight: Dp = 0.dp,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    subtitleExtraHeight: Dp = 0.dp,
    // Stage 1.2 (owner direction): one title that morphs continuously between the
    // small and large sizes (scale + position interpolated from the collapse
    // fraction) instead of Material's two titles cross-fading, and a shorter
    // expanded height. The Chats tab's pull-down header uses it.
    morphTitle: Boolean = false,
) {
    if (morphTitle) {
        MorphTabHeader(scrollBehavior, title, modifier, subtitle, subtitleMinHeight, navigationIcon, actions, subtitleExtraHeight)
        return
    }
    val expandedStyle = pageTitleStyle(expanded = true)
    val collapsedStyle = pageTitleStyle(expanded = false)
    // The bar insets its title by the compact margin itself; on wider windows it moves in with the content's.
    val extraMargin = windowMargin() - MaterialTheme.spacing.windowMarginCompact
    val titles = rememberTwoRowTitles(scrollBehavior)
    // The expanded row's subtitle only while that row shows: collapsed, the row has no height. The collapsed row's
    // stays, as Material sizes that row to what it holds.
    val shownSubtitle: (@Composable (expanded: Boolean) -> Unit)? =
        subtitle?.let { content ->
            { expanded -> if (!expanded || titles.shows(expanded = true)) content(expanded) }
        }
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        TwoRowsTopAppBar(
            title = { expanded ->
                val style = if (expanded) expandedStyle else collapsedStyle
                if (titles.shows(expanded)) title(style) else HiddenTitle(style)
            },
            modifier =
                Modifier
                    .widthIn(max = MaterialTheme.sizes.contentMaxWidth)
                    .padding(horizontal = extraMargin),
            subtitle = shownSubtitle,
            navigationIcon = navigationIcon,
            actions = {
                // The 48 dp circles have no touch target around them: they keep `spacing.small` apart, and the last
                // ends on the compact window margin, mirroring the title, past the bar's own `spacing.extraSmall`.
                Row(
                    modifier =
                        Modifier.padding(
                            end = MaterialTheme.spacing.windowMarginCompact - MaterialTheme.spacing.extraSmall,
                        ),
                    horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions,
                )
            },
            collapsedHeight = MaterialTheme.sizes.denseTopAppBar,
            expandedHeight =
                tabHeaderExpandedHeight(withSubtitle = subtitle != null, subtitleMinHeight) + subtitleExtraHeight,
            colors =
                TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    scrolledContainerColor = Color.Transparent,
                ),
            scrollBehavior = scrollBehavior,
        )
    }
}

/**
 * [TabHeader] with a morphing title (stage 1.2): a single title composed once in the
 * expanded style, scaled down to the collapsed size and centred in the dense row at
 * rest, growing and sliding down as the bar expands — the same "Chats" continuously
 * becoming large, never a small title vanishing while a large one is born below it.
 * Scale, position and height are read in the layout/draw phases from the collapse
 * fraction, so the pull recomposes nothing. The expanded height is the usual one
 * minus [MORPH_HEIGHT_SAVING]: the pull that opens it stays short.
 */
@Composable
private fun MorphTabHeader(
    scrollBehavior: TopAppBarScrollBehavior,
    title: @Composable (style: TextStyle) -> Unit,
    modifier: Modifier,
    subtitle: (@Composable (expanded: Boolean) -> Unit)?,
    subtitleMinHeight: Dp,
    navigationIcon: @Composable () -> Unit,
    actions: @Composable RowScope.() -> Unit,
    subtitleExtraHeight: Dp,
) {
    val expandedStyle = pageTitleStyle(expanded = true)
    val collapsedStyle = pageTitleStyle(expanded = false)
    val spacing = MaterialTheme.spacing
    val collapsedHeight = MaterialTheme.sizes.denseTopAppBar
    val expandedHeight =
        (tabHeaderExpandedHeight(withSubtitle = subtitle != null, subtitleMinHeight) +
            subtitleExtraHeight - MORPH_HEIGHT_SAVING)
            .coerceAtLeast(collapsedHeight + 48.dp)
    val state = scrollBehavior.state
    val density = LocalDensity.current
    SideEffect {
        state.heightOffsetLimit = with(density) { -(expandedHeight - collapsedHeight).toPx() }
    }
    val extraMargin = windowMargin() - spacing.windowMarginCompact
    val titleMargin = extraMargin + spacing.windowMarginCompact
    val collapsedScale =
        (collapsedStyle.fontSize.value / expandedStyle.fontSize.value).coerceIn(0.4f, 1f)
    val expandShows by remember(state) { derivedStateOf { state.collapsedFraction < 1f } }
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Box(
            Modifier
                .widthIn(max = MaterialTheme.sizes.contentMaxWidth)
                .fillMaxWidth()
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints.copy(minHeight = 0))
                    val expand = 1f - state.collapsedFraction
                    val height = collapsedHeight + (expandedHeight - collapsedHeight) * expand
                    layout(placeable.width, height.roundToPx()) { placeable.place(0, 0) }
                },
        ) {
            // The dense row: navigation icon and actions stay put while the title morphs.
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .height(collapsedHeight)
                    .padding(start = extraMargin),
                contentAlignment = Alignment.CenterStart,
            ) { navigationIcon() }
            Row(
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .height(collapsedHeight)
                        .padding(end = titleMargin - spacing.extraSmall),
                horizontalArrangement = Arrangement.spacedBy(spacing.small),
                verticalAlignment = Alignment.CenterVertically,
                content = actions,
            )
            if (subtitle != null && expandShows) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = titleMargin, bottom = spacing.small)
                        .graphicsLayer {
                            val expand = 1f - state.collapsedFraction
                            alpha = expand
                            translationY = (1f - expand) * 10.dp.toPx()
                        },
                ) { subtitle(true) }
            }
            if (subtitle != null && !expandShows) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = titleMargin),
                ) { subtitle(false) }
            }
            // The one morphing title. Stage 3.3 pull perf: it is measured and
            // placed once (at its expanded spot); the pull only moves its
            // graphics layer — scale and translation read in the layer phase
            // — so no pull frame remeasures the title text or relayouts the
            // header around it. The measured height is kept in a plain
            // holder for the layer math.
            val titleHeightPx = remember { floatArrayOf(0f) }
            Box(
                Modifier
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints.copy(minHeight = 0, minWidth = 0))
                        titleHeightPx[0] = placeable.height.toFloat()
                        val yExpanded = collapsedHeight.toPx() - spacing.small.toPx()
                        layout(placeable.width, placeable.height) {
                            placeable.place(titleMargin.roundToPx(), yExpanded.toInt())
                        }
                    }
                    .graphicsLayer {
                        val expand = 1f - state.collapsedFraction
                        val scale = collapsedScale + (1f - collapsedScale) * expand
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0f, 0f)
                        // From centred in the dense row (collapsed) to the
                        // expanded spot it is placed at: translation is the
                        // difference, following the same expand fraction.
                        val scaledHeight = titleHeightPx[0] * scale
                        val yCollapsed = (collapsedHeight.toPx() - scaledHeight) / 2f
                        val yExpanded = collapsedHeight.toPx() - spacing.small.toPx()
                        translationY = (yCollapsed - yExpanded) * (1f - expand)
                    },
            ) { title(expandedStyle) }
        }
    }
}

/** How much shorter the morphing header's expanded height is than the two-row one. */
private val MORPH_HEIGHT_SAVING = 32.dp

/**
 * Which titles of a two-row top app bar ([TwoRowsTopAppBar]) can show, as [scrollBehavior] collapses it
 * (`docs/PERFORMANCE.md`, "Overdraw"): Material composes both rows' titles all the time, the collapsed one at alpha 0
 * while the bar is expanded and the expanded one in a row of no height once it is collapsed. Each is composed only
 * while it can show; the answers change only when the bar starts to collapse or ends collapsed, not as it scrolls.
 */
@Stable
class TwoRowTitles internal constructor(
    state: TopAppBarState,
) {
    private val collapsedShows by derivedStateOf { state.collapsedFraction > 0f }
    private val expandedShows by derivedStateOf { state.collapsedFraction < 1f }

    /** Whether the title of the [expanded] row, or the collapsed one, can show. */
    fun shows(expanded: Boolean): Boolean = if (expanded) expandedShows else collapsedShows
}

/**
 * A hidden title's room ([TwoRowTitles]): the height of one line of [style], measured once per style and density, with
 * no text to compose, lay out or draw. Material sizes the collapsed row to its title at large font scales, hidden or
 * not, so the bar keeps the height it had.
 */
@Composable
fun HiddenTitle(style: TextStyle) {
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val density = LocalDensity.current
    val height =
        remember(style, density) {
            with(density) {
                measurer
                    .measure(HIDDEN_TITLE_SAMPLE, style, maxLines = 1)
                    .size.height
                    .toDp()
            }
        }
    Spacer(Modifier.height(height))
}

/** The text whose line [HiddenTitle] measures: its height is the line's, whatever the title says. */
private const val HIDDEN_TITLE_SAMPLE = " "

/** [TwoRowTitles] for [scrollBehavior]'s bar. */
@Composable
fun rememberTwoRowTitles(scrollBehavior: TopAppBarScrollBehavior): TwoRowTitles {
    val state = scrollBehavior.state
    return remember(state) { TwoRowTitles(state) }
}

/**
 * A tab's title as [TabHeader] shows it: [text] in [style], one line, a heading for screen readers; at a large font
 * scale a long title gets smaller rather than cut off.
 */
@Composable
fun TabHeaderTitle(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        modifier = modifier.semantics { heading() },
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(maxFontSize = style.fontSize),
        style = style,
    )
}

/**
 * The style of a tab's or a settings page's title (`docs/DESIGN_SYSTEM.md` §13.2, §13.10): `displaySmallEmphasized` on
 * the [expanded] row, `titleLargeEmphasized` on the collapsed one, at the normal width, with the emphasized roundness
 * and weight, so a long title or a translation keeps its line.
 */
@Composable
@ReadOnlyComposable
fun pageTitleStyle(expanded: Boolean): TextStyle =
    if (expanded) MaterialTheme.typography.displaySmallEmphasized else MaterialTheme.typography.titleLargeEmphasized

/**
 * [TabHeader]'s expanded height: the collapsed row, then the title's line in `displaySmall`'s line height, then
 * [withSubtitle] a line as tall as `labelLarge`'s (the Chats tab's status line, or the connection pill in its place)
 * and at least [subtitleMinHeight], and the room below them, in the current font scale.
 */
@Composable
fun tabHeaderExpandedHeight(
    withSubtitle: Boolean,
    subtitleMinHeight: Dp = 0.dp,
): Dp {
    val typography = MaterialTheme.typography
    val spacing = MaterialTheme.spacing
    val lines =
        with(LocalDensity.current) {
            val title = typography.displaySmallEmphasized.lineHeight.toDp()
            if (withSubtitle) {
                title + maxOf(typography.labelLarge.lineHeight.toDp() + spacing.extraSmall * 2, subtitleMinHeight)
            } else {
                title
            }
        }
    return MaterialTheme.sizes.denseTopAppBar + lines + spacing.medium
}

/**
 * The size of an action button in [TabHeader]'s actions: a 48 dp tonal circle (`sizes.headerAction`,
 * `docs/DESIGN_SYSTEM.md` §13.2).
 */
@Composable
fun tabHeaderActionSize(): Dp = MaterialTheme.sizes.headerAction
