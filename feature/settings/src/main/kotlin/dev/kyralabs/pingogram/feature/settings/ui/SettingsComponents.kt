package dev.kyralabs.pingogram.feature.settings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialSnackbarHost as SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialTwoRowsTopAppBar as TwoRowsTopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.component.HiddenTitle
import dev.kyralabs.pingogram.core.ui.component.RoundBackButton
import dev.kyralabs.pingogram.core.ui.component.pageTitleStyle
import dev.kyralabs.pingogram.core.ui.component.rememberTwoRowTitles
import dev.kyralabs.pingogram.core.ui.component.topOnly
import dev.kyralabs.pingogram.core.ui.component.windowMargin
import dev.kyralabs.pingogram.core.ui.component.withTop
import dev.kyralabs.pingogram.core.ui.theme.isAmoledBlack
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.core.ui.glass.glassAuroraBackground
import dev.kyralabs.pingogram.feature.settings.R

// The frame every settings screen shares (docs/DESIGN_SYSTEM.md §6, "Settings rows"): a transparent medium flexible
// top bar on the page's `surfaceContainerHigh` (settingsPageColor), and below it the page's groups of rows
// (SettingsGroup), with their headings and notes.

/**
 * The color of a settings page, behind its groups and its top bar (`docs/DESIGN_SYSTEM.md` §2.2). Its rows sit on
 * `surface`, the segmented list item's container color: lighter than the page in light themes and darker in dark ones,
 * so each row stands out from the page in both themes. One step above the floating navigation bar's `surfaceContainer`,
 * so the bar stands apart from the page it floats over. With AMOLED black the page is true black (`surface`) and its
 * rows move to `surfaceContainer` ([settingsRowColors], owner decision D22).
 */
@Composable
@ReadOnlyComposable
internal fun settingsPageColor(): Color =
    // Stage 2.3: translucent so the aurora wallpaper shows through
    // Settings/Appearance too (AMOLED black stays opaque by choice).
    if (isAmoledBlack()) {
        MaterialTheme.colorScheme.surface
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh.copy(
            // Stage 4.8: with a global wallpaper set, thin the veil so
            // the wallpaper (and the glass refracting it) actually shows.
            alpha = if (dev.kyralabs.pingogram.core.ui.glass.GlassSettings.backgroundUri != null) 0.18f else 0.52f,
        )
    }

/**
 * A settings page pushed above the Settings tab, or shown beside Settings home on expanded windows: a medium flexible
 * top app bar ([SettingsTopBar]) with back, [title] and [actions] at its end, as Settings home has, collapsing as the
 * page scrolls, and [content] in [SettingsContent]. The floating navigation bar hides on pushed screens, so the content
 * keeps clear of [contentWindowInsets] only: the system bars, and the keyboard too on pages with text fields.
 */
@Composable
internal fun SettingsPageScaffold(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    actions: (@Composable RowScope.() -> Unit)? = null,
    contentWindowInsets: WindowInsets = ScaffoldDefaults.contentWindowInsets,
    content: @Composable ColumnScope.() -> Unit,
) {
    SettingsPageFrame(title, onBack, modifier, snackbarHostState, actions, contentWindowInsets) { innerPadding ->
        SettingsContent(innerPadding, content = content)
    }
}

/**
 * [SettingsPageScaffold] around a [body] of its own, for a page that lays out its content itself, e.g. a lazy list in
 * a [SettingsBody]; [body] gets the `Scaffold`'s inner padding. The back button, a tonal circle ([RoundBackButton],
 * `docs/DESIGN_SYSTEM.md` §13.10), shows unless [LocalSettingsBackButton] says the page sits beside Settings home,
 * where there is nothing to go back to.
 */
@Composable
internal fun SettingsPageFrame(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    actions: (@Composable RowScope.() -> Unit)? = null,
    contentWindowInsets: WindowInsets = ScaffoldDefaults.contentWindowInsets,
    body: @Composable (innerPadding: PaddingValues) -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val backButton = LocalSettingsBackButton.current
    Scaffold(
        // Stage 4.0: page root paints its own aurora (opaque), background
        // and foreground slide as one layer; the page color veils it.
        modifier = modifier.glassAuroraBackground().nestedScroll(scrollBehavior.nestedScrollConnection),
        // The page's color, which the transparent top bar shares.
        containerColor = settingsPageColor(),
        topBar = {
            SettingsTopBar(
                title = title,
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    if (backButton) {
                        RoundBackButton(
                            label = stringResource(R.string.settings_back),
                            onClick = onBack,
                            modifier = Modifier.padding(start = barEdgeInset(), end = MaterialTheme.spacing.large),
                        )
                    }
                },
                actions = actions,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = contentWindowInsets,
    ) { innerPadding ->
        body(innerPadding)
    }
}

/**
 * Whether a settings page shows its back button: everywhere but on the page Settings home opened beside itself on an
 * expanded window (`docs/DESIGN_SYSTEM.md` §7), as the conversation beside the chat list has none. System back closes
 * that page all the same.
 */
internal val LocalSettingsBackButton = compositionLocalOf { true }

/**
 * The top bar of Settings home and its pages (`docs/DESIGN_SYSTEM.md` §3.3, §6, decision D8): Material's medium
 * flexible bar, [title] in `headlineMediumEmphasized` on its expanded row and `titleLargeEmphasized` collapsed, which
 * [scrollBehavior] collapses as the page scrolls. It is `MediumFlexibleTopAppBar` built from its own parts,
 * [TwoRowsTopAppBar] with the medium flexible heights, whose title slot says which row it fills, so the title's style
 * never depends on the bar's text styles. Transparent on the page's color and as wide as the page's column below it,
 * inside the same window margin, so the title lines up with the groups on wide windows.
 */
@Composable
internal fun SettingsTopBar(
    title: String,
    scrollBehavior: TopAppBarScrollBehavior,
    navigationIcon: @Composable () -> Unit = {},
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    // The bar's own insets match the compact margin; on wider windows it moves in with the content's.
    val extraMargin = windowMargin() - MaterialTheme.spacing.windowMarginCompact
    val titles = rememberTwoRowTitles(scrollBehavior)
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        TwoRowsTopAppBar(
            title = { expanded ->
                if (titles.shows(expanded)) {
                    SettingsTopBarTitle(title, expanded)
                } else {
                    // The style SettingsTopBarTitle takes on that row.
                    HiddenTitle(pageTitleStyle(expanded))
                }
            },
            modifier =
                Modifier
                    .widthIn(max = MaterialTheme.sizes.contentMaxWidth)
                    .padding(horizontal = extraMargin),
            navigationIcon = navigationIcon,
            // Nothing at the bar's end on a page without actions, not an empty row that takes the title's room.
            actions = {
                if (actions != null) {
                    Row(
                        modifier = Modifier.padding(end = barEdgeInset()),
                        verticalAlignment = Alignment.CenterVertically,
                        content = actions,
                    )
                }
            },
            collapsedHeight = TopAppBarDefaults.MediumAppBarCollapsedHeight,
            expandedHeight = settingsTopBarExpandedHeight(),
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
 * [title] on the bar's [expanded] row or its collapsed one,
 * in the tabs' title styles ([pageTitleStyle], `docs/DESIGN_SYSTEM.md` §13.10): `displaySmallEmphasized` on one line,
 * `titleLargeEmphasized` collapsed. At a large font scale a long title gets smaller rather than cut off.
 */
@Composable
internal fun SettingsTopBarTitle(
    title: String,
    expanded: Boolean,
) {
    val style = pageTitleStyle(expanded)
    Text(
        text = title,
        // Expanded, it starts `spacing.small` in from the window margin, as Android's Settings starts its own.
        modifier =
            Modifier
                .padding(start = if (expanded) MaterialTheme.spacing.small else 0.dp)
                .semantics { heading() },
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(maxFontSize = style.fontSize),
        style = style,
    )
}

/**
 * The body of a settings screen below its top bar, on the page's color: it starts below the bar, so what scrolls in
 * it never shows through the transparent bar, and [content] gets the rest of the `Scaffold`'s [innerPadding] (the sides
 * and the bottom: system bars, the floating navigation bar) to pad what it shows, so it scrolls behind them. Both are
 * read in the layout phase, so a collapsing bar moves the body without recomposing.
 */
@Composable
internal fun SettingsBody(
    innerPadding: PaddingValues,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.(contentPadding: PaddingValues) -> Unit,
) {
    val belowBar = remember(innerPadding) { innerPadding.topOnly() }
    val contentPadding = remember(innerPadding) { innerPadding.withTop(0.dp) }
    Box(
        modifier
            .consumeWindowInsets(innerPadding)
            .fillMaxSize()
            .padding(belowBar),
    ) { content(contentPadding) }
}

/**
 * The scrolling body of a settings screen ([SettingsBody]): [content]'s groups one below the other, [groupSpacing]
 * apart, as wide as a single column of content gets (`MaterialTheme.sizes.contentMaxWidth`) and centered on wider
 * windows, inside the window margin ([windowMargin]: 16 dp on compact windows, 24 dp on medium and wider ones). The
 * end of the content keeps clear of [innerPadding]'s bottom (system bars, the floating navigation bar).
 */
@Composable
internal fun SettingsContent(
    innerPadding: PaddingValues,
    modifier: Modifier = Modifier,
    groupSpacing: Dp = settingsGroupSpacing(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val margin = windowMargin()
    // Stage 4.3 enter jank: a settings page's body is one scrolling
    // Column that composes and measures every row (below the fold
    // included) in its first frame, which ate the push transition's
    // first frames — tap, stall, then the page slides (Back is
    // smooth: the page below is already composed). The scaffold,
    // top bar and aurora slide in first; the body composes one
    // frame later, while the page is already moving.
    var bodyReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        bodyReady = true
    }
    SettingsBody(innerPadding, modifier) { contentPadding ->
        if (!bodyReady) return@SettingsBody
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(contentPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier =
                    Modifier
                        .widthIn(max = MaterialTheme.sizes.contentMaxWidth)
                        .fillMaxWidth()
                        .padding(
                            start = margin,
                            end = margin,
                            top = MaterialTheme.spacing.small,
                            // Stage 4.0: clear of the floating bar with room
                            // to spare, so the last row can always scroll
                            // fully into view (owner: 设置里面到不了).
                            bottom = MaterialTheme.spacing.extraLarge + 72.dp,
                        ),
                verticalArrangement = Arrangement.spacedBy(groupSpacing),
                content = content,
            )
        }
    }
}

/**
 * A group's [title]: a heading in `titleSmall` and `primary` (`docs/DESIGN_SYSTEM.md` §6, owner decision 2026-11-19),
 * `spacing.small` in from the rows' edge, as its footer ([SettingsFooter]).
 */
@Composable
internal fun SettingsSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        modifier =
            modifier
                .padding(start = MaterialTheme.spacing.small, bottom = MaterialTheme.spacing.small)
                .semantics { heading() },
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.titleSmall,
    )
}

/**
 * A note below a group: `bodyMedium` in `onSurfaceVariant`, in line with the group's header ([SettingsSectionHeader]).
 */
@Composable
internal fun SettingsFooter(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        modifier =
            modifier.padding(
                start = MaterialTheme.spacing.small,
                end = MaterialTheme.spacing.small,
                top = MaterialTheme.spacing.small,
            ),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
    )
}

/**
 * How the rows of a settings page's lazy list are laid out and animated: at most [maxWidth] wide (the settings pages'
 * column) with [margin]s, on the [motionScheme]'s springs.
 */
internal class SettingsListRowStyle(
    val maxWidth: Dp,
    val margin: Dp,
    val motionScheme: MotionScheme,
)

/**
 * A row of a settings page's lazy list: as wide as the page's column, with its margins, sliding on its springs; with
 * [animatePlacement] false it moves at once, e.g. while a finger drags it.
 */
internal fun Modifier.settingsListRow(
    scope: LazyItemScope,
    style: SettingsListRowStyle,
    animatePlacement: Boolean = true,
): Modifier =
    with(scope) {
        this@settingsListRow
            .animateItem(
                fadeInSpec = style.motionScheme.defaultEffectsSpec(),
                placementSpec = if (animatePlacement) style.motionScheme.defaultSpatialSpec() else null,
                fadeOutSpec = style.motionScheme.fastEffectsSpec(),
            ).widthIn(max = style.maxWidth)
            .fillMaxWidth()
            .padding(horizontal = style.margin)
    }
