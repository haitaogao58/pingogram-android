package dev.kyralabs.pingogram.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.R
import dev.kyralabs.pingogram.core.ui.component.animateColorProducer
import dev.kyralabs.pingogram.core.ui.component.floatingNavigationBarHeight
import dev.kyralabs.pingogram.core.ui.component.revealHorizontally
import dev.kyralabs.pingogram.core.ui.glass.liquidGlass
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.core.ui.trace.CloseChatTrace
import dev.kyralabs.pingogram.navigation.TopLevelDestination
import kotlinx.coroutines.launch
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * [PingogramNavigationBar] while [visible] (`docs/DESIGN_SYSTEM.md` §6.1): it slides in from below by its own height on
 * the motion scheme's default spatial spring while it fades in on the default effects spring, and slides away and fades
 * out on the fast ones. The slide and the fade are read in the draw phase, so they never recompose or relayout.
 *
 * Hidden, it stays composed, but is neither placed (drawn, touched) nor in the semantics tree. Screens pushed above a
 * tab hide it, and composing it anew on the way back, its labels measured again ([labelsFit]), would add to the frame
 * that composes the tab's screen again, at the start of the back transition.
 *
 * [selected] is the tab the user is on, also while a screen pushed above it hides the bar, so the bar slides away and
 * back as it was instead of deselecting its tab on the way out and selecting it again on the way in. [accountMenu] is
 * the Settings tab's ([PingogramNavigationBar]).
 *
 * At a start the shell's first frame knows no tab yet ([selected] null), so the bar is hidden; it comes with the first
 * tab already in place, as nothing showed before it to slide or fade from. A fade there would draw the bar, its New
 * chat button and the tab's icon into offscreen layers in every start (`docs/PERFORMANCE.md` §5).
 */
@Composable
internal fun FloatingNavigationBar(
    visible: Boolean,
    selected: TopLevelDestination?,
    onSelect: (TopLevelDestination) -> Unit,
    modifier: Modifier = Modifier,
    accountMenu: AccountMenuActions? = null,
    newChat: (@Composable () -> Unit)? = null,
) {
    val motionScheme = MaterialTheme.motionScheme
    // 1 while shown, 0 while hidden: how far the bar is in its place, and its alpha. Made again once the first tab is
    // known, from where the bar then is, so it starts there.
    val tabKnown = selected != null
    val position = remember(tabKnown) { Animatable(if (visible) 1f else 0f) }
    val alpha = remember(tabKnown) { Animatable(if (visible) 1f else 0f) }
    val placed = remember(alpha) { derivedStateOf { alpha.value > 0f } }
    // The same modifier whether shown or not, reading [visible] where it places the bar: coming back only places it
    // again, and measures nothing, in the frame that shows it (Back's second frame, which draws the list for the first
    // time).
    val shown = rememberUpdatedState(visible)
    val placement = remember(placed) { Modifier.placedWhile { shown.value || placed.value } }
    // Read as the composition applies, so the mark lands in the frame that shows the bar again, not in a later one.
    val wasVisible = remember { booleanArrayOf(visible) }
    SideEffect {
        if (visible && !wasVisible[0]) CloseChatTrace.mark(CloseChatTrace.NAV_BAR_SHOW)
        wasVisible[0] = visible
    }
    LaunchedEffect(visible, position, alpha) {
        val target = if (visible) 1f else 0f
        launch {
            position.animateTo(
                target,
                if (visible) motionScheme.defaultSpatialSpec() else motionScheme.fastSpatialSpec(),
            )
        }
        alpha.animateTo(target, if (visible) motionScheme.defaultEffectsSpec() else motionScheme.fastEffectsSpec())
    }
    PingogramNavigationBar(
        selected = selected,
        onSelect = onSelect,
        accountMenu = accountMenu,
        newChat = newChat,
        modifier =
            modifier
                .then(placement)
                .then(if (visible) Modifier else Modifier.clearAndSetSemantics {})
                .graphicsLayer {
                    translationY = (1f - position.value) * size.height
                    this.alpha = alpha.value.coerceIn(0f, 1f)
                },
    )
}

/** Places this content only while [placed]; otherwise it is measured but neither drawn nor reached by touches. */
private fun Modifier.placedWhile(placed: () -> Boolean): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) { if (placed()) placeable.place(0, 0) }
    }

/**
 * The navigation bar of compact windows (`docs/DESIGN_SYSTEM.md` §6.1, owner decision 2026-11-13): a pill that floats
 * over the content and holds the [TopLevelDestination]s as tabs. It takes less height than a navigation bar and keeps
 * the tabs within thumb's reach. Search opens from the Chats tab's header (owner decision 2026-11-06).
 *
 * Material has no floating navigation bar component. The pill takes the floating toolbar's shape and elevation on
 * `surfaceContainerHigh`, a tonal step above the content it floats over (§6.1, as Google Photos' bar); Material's
 * [HorizontalFloatingToolbar] itself is at least 64 dp tall, so the pill is a [Surface] of
 * `sizes.floatingNavigationBar` (56 dp). The tabs are built from tokens: the selected tab shows its filled icon and
 * label on a tinted pill (`secondaryContainer` / `onSecondaryContainer`), the others their label in `onSurfaceVariant`.
 * Where the labels do not fit (narrow phones, large font scales: measured, never cut, [labelsFit]), the other tabs show
 * their outlined icon instead, named for screen readers by the label. With an [accountMenu], a long press on the
 * Settings tab opens it ([AccountMenuAnchor]).
 *
 * [newChat] (the Chats tab's round "New chat", [BarNewChatButton], or the Contacts tab's "Add contact") sits
 * `spacing.small` beside the pill, at its end. The pill stays centred in the window; only where it and the button's
 * room would not fit side by side does it move toward the start, by what is missing, on every tab alike, so switching
 * tabs never moves it.
 */
@Composable
internal fun PingogramNavigationBar(
    selected: TopLevelDestination?,
    onSelect: (TopLevelDestination) -> Unit,
    modifier: Modifier = Modifier,
    accountMenu: AccountMenuActions? = null,
    newChat: (@Composable () -> Unit)? = null,
) {
    val gap = MaterialTheme.spacing.small
    val buttonWidth = MaterialTheme.sizes.floatingNavigationBar
    BoxWithConstraints(modifier.padding(horizontal = FloatingToolbarDefaults.ScreenOffset)) {
        // The button's room is kept on every tab, so changing tabs never switches labels and icons.
        val showLabels = labelsFit(maxWidth - buttonWidth - gap)
        PillAndButton(gap, buttonWidth) {
            // Stage 0 liquid glass: the pill refracts the navigation content behind it
            // (LocalGlassBackdrop, provided by PingogramApp). Thin tint only — a deepened
            // surface would eat the refraction (AiYuPlayer first law).
            val pillShape = FloatingToolbarDefaults.ContainerShape
            CompositionLocalProvider(
                LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant,
            ) {
                Box(
                    Modifier
                        .clip(pillShape)
                        .liquidGlass(
                            shape = pillShape,
                            tint = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.05f),
                            edgeAlpha = 0f,
                        ),
                ) {
                    NavigationTabs(selected, onSelect, showLabels, accountMenu)
                }
            }
            newChat?.invoke()
        }
    }
}

/**
 * The pill, then the New chat button `gap` after it where there is one: the pill centred in the width, moving toward
 * the start only by what the two would otherwise miss. The button's room ([buttonWidth]) counts on every tab, so the
 * pill sits in the same place whether the button shows or not: where the labels leave too little room, the pill sits a
 * little off centre on every tab rather than moving as the button comes and goes.
 */
@Composable
private fun PillAndButton(
    gap: Dp,
    buttonWidth: Dp,
    content: @Composable () -> Unit,
) {
    Layout(content = content) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val pill = measurables[0].measure(loose)
        val button = measurables.getOrNull(1)?.measure(loose)
        val gapPx = gap.roundToPx()
        val width = constraints.maxWidth
        val height = maxOf(pill.height, button?.height ?: 0)
        val centred = (width - pill.width) / 2
        val room = maxOf(button?.width ?: 0, buttonWidth.roundToPx())
        val missing = centred + pill.width + gapPx + room - width
        val pillX = (centred - missing.coerceAtLeast(0)).coerceAtLeast(0)
        layout(width, height) {
            pill.placeRelative(pillX, (height - pill.height) / 2)
            button?.placeRelative(pillX + pill.width + gapPx, (height - button.height) / 2)
        }
    }
}

/** The bar's tabs in its pill, the Settings tab with the [accountMenu] where there is one. */
@Composable
private fun NavigationTabs(
    selected: TopLevelDestination?,
    onSelect: (TopLevelDestination) -> Unit,
    showLabels: Boolean,
    accountMenu: AccountMenuActions?,
) {
    Row(
        Modifier
            .height(floatingNavigationBarHeight())
            .padding(horizontal = MaterialTheme.spacing.small)
            .selectableGroup(),
    ) {
        // The selected tab's pill and its content: a liquid-glass pill (stage 1) — translucent
        // secondaryContainer over the refracted content, never the solid lavender of stage 0.
        val colors = MaterialTheme.colorScheme
        val selectedColors = colors.secondaryContainer.copy(alpha = 0.32f) to colors.onSecondaryContainer
        // Made again when the first tab is selected, at a start: its icon, indicator and color are there at once, with
        // nothing shown before to come from, and its icon draws no offscreen layer for a fade.
        key(selected != null) {
            TopLevelDestination.entries.forEach { destination ->
                val isSelected = destination == selected
                AccountMenuAnchor(
                    menu = accountMenu?.state?.takeIf { destination == TopLevelDestination.Settings },
                    onSwitch = { accountMenu?.onSwitch?.invoke(it) },
                    onAdd = { accountMenu?.onAdd?.invoke() },
                    modifier = Modifier.fillMaxHeight(),
                ) { trigger ->
                    NavigationTab(
                        destination = destination,
                        selected = isSelected,
                        showLabel = showLabels || isSelected,
                        selectedColors = selectedColors,
                        onClick = { onSelect(destination) },
                        modifier = Modifier.fillMaxHeight().then(trigger),
                    )
                }
            }
        }
    }
}

/**
 * One tab: a pill-shaped `Role.Tab` in [selectedColors] (pill, content) whose icon slides in when it is selected,
 * and whose indicator grows along one axis from the tab's center on the motion scheme's fast spatial spring while it
 * fades in on the default effects spring, as Material's navigation indicator does. The indicator's width and alpha and
 * the content's color are read in the draw phase, and the icon's width and the selected tab's extra room in the layout
 * phase ([revealHorizontally]), so none of them recomposes.
 */
@Composable
private fun NavigationTab(
    destination: TopLevelDestination,
    selected: Boolean,
    showLabel: Boolean,
    selectedColors: Pair<Color, Color>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val motionScheme = MaterialTheme.motionScheme
    val spacing = MaterialTheme.spacing
    val label = stringResource(destination.label)
    val (indicatorColor, selectedContent) = selectedColors
    val indicatorAlpha = animateFloatAsState(if (selected) 1f else 0f, motionScheme.defaultEffectsSpec())
    val indicatorWidth = animateFloatAsState(if (selected) 1f else 0f, motionScheme.fastSpatialSpec())
    val contentColor =
        animateColorProducer(
            targetValue = if (selected) selectedContent else LocalContentColor.current,
            animationSpec = motionScheme.defaultEffectsSpec(),
        )
    // The tab takes touches over the pill's whole height (56 dp, `REQUIREMENTS.md` §6.3), its indicator and ripple
    // drawn inset by the pill's padding.
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier =
            modifier
                // "nav_chats", "nav_contacts"…: the benchmark's journeys switch tabs by it (docs/PERFORMANCE.md §2).
                .testTag("nav_${destination.name.lowercase()}")
                .selectable(
                    selected = selected,
                    onClick = onClick,
                    role = Role.Tab,
                    interactionSource = interactionSource,
                    indication = null,
                ).clip(CircleShape)
                .indication(interactionSource, ripple()),
    ) {
        // The selected indicator as real liquid glass (stage 1): it refracts the content behind
        // the bar with a highlight edge, translucent so text bends through it. Its width and
        // alpha follow the springs in the draw phase, scaling from the tab's center.
        // matchParentSize, never fillMaxSize: fillMaxSize made the first tab measure
        // as wide as the whole bar, squeezing the other tabs out of existence
        // (stage 1.1 screenshot: only the selected Chats capsule remained).
        Box(
            Modifier
                .matchParentSize()
                .padding(vertical = spacing.small)
                .graphicsLayer {
                    scaleX = indicatorWidth.value.coerceAtLeast(0f)
                    alpha = indicatorAlpha.value.coerceIn(0f, 1f)
                }.clip(CircleShape)
                .liquidGlass(shape = CircleShape, tint = indicatorColor, edgeAlpha = 0f),
        )
        Row(
            modifier =
                Modifier
                    .fillMaxHeight()
                    .padding(vertical = spacing.small)
                    .padding(horizontal = spacing.medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
        // The selected tab's extra room at each side, growing with its indicator in the layout phase. Kept within
        // 0..1, as the tab being left cannot go below 0: the spring's overshoot would otherwise widen the pill.
        val extraRoom =
            Modifier
                .revealHorizontally { indicatorWidth.value.coerceIn(0f, 1f) }
                .width(spacing.large - spacing.medium)
        Spacer(extraRoom)
        TabIcon(destination, selected, showLabel, label, contentColor)
        if (showLabel) {
            val typography = MaterialTheme.typography
            Text(
                text = label,
                color = contentColor,
                style = if (selected) typography.labelLargeEmphasized else typography.labelLarge,
                maxLines = 1,
            )
        }
            Spacer(extraRoom)
        }
    }
}

/**
 * The tab's icon, shown while it is selected or has no label: its width and opacity follow on the fast springs in the
 * layout and draw phases.
 */
@Composable
private fun TabIcon(
    destination: TopLevelDestination,
    selected: Boolean,
    showLabel: Boolean,
    label: String,
    contentColor: ColorProducer,
) {
    val iconShown = selected || !showLabel
    val iconWidth = animateFloatAsState(if (iconShown) 1f else 0f, MaterialTheme.motionScheme.fastSpatialSpec())
    val iconAlpha = animateFloatAsState(if (iconShown) 1f else 0f, MaterialTheme.motionScheme.fastEffectsSpec())
    Row(
        modifier =
            Modifier
                // Within 0..1, so the icons coming and going add up to the same width and the pill stays put.
                .revealHorizontally { iconWidth.value.coerceIn(0f, 1f) }
                .graphicsLayer { alpha = iconAlpha.value },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val painter = painterResource(if (selected) destination.selectedIcon else destination.unselectedIcon)
        Icon(
            painter = remember(painter, contentColor) { TintedPainter(painter, contentColor) },
            // Without a label, the icon names the tab.
            contentDescription = if (showLabel) null else label,
            tint = Color.Unspecified,
        )
        if (showLabel) Spacer(Modifier.width(MaterialTheme.spacing.small))
    }
}

/**
 * [painter] tinted with [tint], read in the draw phase. It draws as `Icon(tint = color)` does (the painter with a
 * `ColorFilter.tint`), where material3's `Icon(tint = ColorProducer)` would tint a graphics layer around it.
 */
private class TintedPainter(
    private val painter: Painter,
    private val tint: ColorProducer,
) : Painter() {
    override val intrinsicSize: Size get() = painter.intrinsicSize

    override fun DrawScope.onDraw() {
        with(painter) { draw(size, colorFilter = ColorFilter.tint(tint())) }
    }
}

/**
 * Whether every tab can show its label in [maxWidth], the bar's room beside the New chat button. Measured for the
 * widest selection (the tab that grows most when emphasized and given its icon and wider padding), so selecting another
 * tab never switches between labels and icons. The labels' width comes from [NavigationLabelWidths], which measured it
 * off the first frame, or once per process.
 */
@Composable
private fun labelsFit(maxWidth: Dp): Boolean {
    val spacing = MaterialTheme.spacing
    val density = LocalDensity.current
    val key = rememberNavigationLabelsKey()
    // Measured off the first frame by NavigationLabelWidths.warmUp; measured here only where it did not.
    val textMeasurer = rememberTextMeasurer(cacheSize = 0)
    val labelsWidth = remember(key) { NavigationLabelWidths.widthPx(key) { textMeasurer } }
    return with(density) {
        val tabPadding = spacing.medium * 2 * (key.labels.size - 1) + spacing.large * 2
        val icon = ICON_SIZE + spacing.small
        val toolbarPadding = spacing.small * 2
        labelsWidth.toDp() + tabPadding + icon + toolbarPadding <= maxWidth
    }
}

/** Material Symbols are 24 dp (`docs/DESIGN_SYSTEM.md` §8). */
private val ICON_SIZE = 24.dp

@PingogramPreviews
@Composable
private fun PingogramNavigationBarPreview() {
    PingogramPreview {
        PingogramNavigationBar(selected = TopLevelDestination.Chats, onSelect = {})
    }
}
