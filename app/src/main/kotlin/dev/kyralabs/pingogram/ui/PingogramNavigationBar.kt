package dev.kyralabs.pingogram.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.TextAutoSize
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.kyralabs.pingogram.R
import dev.kyralabs.pingogram.core.ui.component.floatingNavigationBarHeight
import dev.kyralabs.pingogram.core.ui.component.revealHorizontally
import dev.kyralabs.pingogram.core.ui.glass.GlassCanonical
import dev.kyralabs.pingogram.core.ui.glass.liquidGlass
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.theme.PageMotion
import dev.kyralabs.pingogram.core.ui.theme.PageTransition
import dev.kyralabs.pingogram.core.ui.theme.glassSlideSpec
import dev.kyralabs.pingogram.core.ui.theme.scaledToDistance
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.core.ui.trace.CloseChatTrace
import dev.kyralabs.pingogram.navigation.TopLevelDestination
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * [PingogramNavigationBar] while [visible] (`docs/DESIGN_SYSTEM.md` §6.1): it slides in from below by its own height
 * and fades with the same value. While a page move's transition session drives it, that value is
 * `1 - progress` of the session itself — out with the unfold that covers it, back with the fold, and
 * following a back gesture's finger — with no clock of its own; only hides with no page move behind
 * them (selection mode, a settings detail pane) run its own linear clock ([PageMotion]). Read in the
 * draw phase, so it never recomposes or relayouts.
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
    // 1 while shown, 0 while hidden: how far the bar is in its place; its alpha is the same
    // value, so position and opacity can never disagree (an invisible bar eating touches, or
    // a visible one not yet touchable). While a transition session drives the bar the value
    // is the session's 1 - progress, read directly in the draw phase; [position] is then only
    // shadow-synced to it, so the hand-off back to the bar's own clock never jumps. Made
    // again once the first tab is known, from where the bar then is, so it starts there.
    val tabKnown = selected != null
    val position = remember(tabKnown) { Animatable(if (visible) 1f else 0f) }
    val sessionDriven = remember { derivedStateOf { PageTransition.hasBarSession } }
    val placed =
        remember(position) {
            derivedStateOf { (PageTransition.barPosition() ?: position.value) > 0f }
        }
    // Touchable only while it is coming back and mostly there: sliding out it must not eat
    // the tap meant for the page, sliding in its invisible half must not block the list.
    val touchable by remember(position, visible) {
        derivedStateOf { visible && (PageTransition.barPosition() ?: position.value) >= 0.5f }
    }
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
    LaunchedEffect(visible, position, sessionDriven.value) {
        if (sessionDriven.value) {
            // The session's progress is the bar's position (draw phase below); keep the
            // bar's own value synced to it so taking over again is seamless.
            snapshotFlow { PageTransition.barPosition() }.collect { sessionPosition ->
                if (sessionPosition != null) position.snapTo(sessionPosition)
            }
        } else {
            // No page move behind this hide/show (selection mode, a detail pane): the
            // page clock, linear, out over the unfold's span and back over the fold's.
            // Interrupted, it reverses from where it stands at that speed.
            val target = if (visible) 1f else 0f
            val spec = if (visible) PageMotion.exitSpec() else PageMotion.enterSpec()
            position.animateTo(target, spec.scaledToDistance(kotlin.math.abs(target - position.value)))
        }
    }
    PingogramNavigationBar(
        selected = selected,
        onSelect = onSelect,
        accountMenu = accountMenu,
        newChat = newChat,
        touchable = touchable,
        modifier =
            modifier
                .then(placement)
                .then(if (visible) Modifier else Modifier.clearAndSetSemantics {})
                .graphicsLayer {
                    val barPosition = PageTransition.barPosition() ?: position.value
                    translationY = (1f - barPosition) * size.height
                    this.alpha = barPosition.coerceIn(0f, 1f)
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
    touchable: Boolean = true,
) {
    val gap = MaterialTheme.spacing.small
    BoxWithConstraints(modifier.padding(horizontal = FloatingToolbarDefaults.ScreenOffset)) {
        PillAndButton(gap) {
            // Stage 0 liquid glass: the pill refracts the navigation content behind it
            // (LocalGlassBackdrop, provided by PingogramApp). Thin tint only — a deepened
            // surface would eat the refraction (AiYuPlayer first law).
            val pillShape = FloatingToolbarDefaults.ContainerShape
            CompositionLocalProvider(
                LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant,
            ) {
                Box(
                    Modifier
                        // Stage 1.2: fixed-width pill, centred; four equal slots inside,
                        // selection never widens a tab (owner screenshot feedback).
                        // Stage 2: 360 dp squeezed the selected tab's icon+label
                        // against the slot edge at the owner's font scale; 400 dp
                        // (still centred, still fixed equal slots) gives each
                        // slot room to breathe. Glass parameters unchanged.
                        .widthIn(max = 368.dp) // stage2.2: floating capsule again, not near-full-width (glass params unchanged)
                        .fillMaxWidth()
                        .clip(pillShape)
                        .liquidGlass(
                            shape = pillShape,
                            tint = GlassCanonical.surfaceTint(MaterialTheme.colorScheme),
                            // Canonical bar sampling, explicit (stage 3.9
                            // round 2 audit): full resolution, never compact.
                            sampleBackdrop = true,
                            compactSample = false,
                        ),
                ) {
                    NavigationTabs(selected, onSelect, accountMenu, touchable)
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
    content: @Composable () -> Unit,
) {
    Layout(content = content) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val pill = measurables[0].measure(loose)
        val button = measurables.getOrNull(1)?.measure(loose)
        val gapPx = gap.roundToPx()
        val width = constraints.maxWidth
        // Stage 1.2: the pill is always horizontally centred (it sat left of centre
        // because room was reserved beside it for the button). The add-contact
        // button floats above the pill's end instead of beside it, so it neither
        // shifts the pill nor collides with it.
        val pillX = (width - pill.width) / 2
        layout(width, pill.height) {
            pill.placeRelative(pillX, 0)
            button?.placeRelative(
                pillX + pill.width - button.width,
                -(button.height + gapPx * 2), // stage2.2: clears the row above the bar
            )
        }
    }
}

/** The bar's tabs in its pill, the Settings tab with the [accountMenu] where there is one. */
@Composable
private fun NavigationTabs(
    selected: TopLevelDestination?,
    onSelect: (TopLevelDestination) -> Unit,
    accountMenu: AccountMenuActions?,
    touchable: Boolean,
) {
    // Frozen while a page moves: the indicator/icon/colour spring never runs against the
    // page's linear clock. It catches up once the page has landed.
    var shownSelected by remember { mutableStateOf(selected) }
    LaunchedEffect(selected, PageTransition.active) {
        if (!PageTransition.active) shownSelected = selected
    }
    Row(
        Modifier
            .height(floatingNavigationBarHeight())
            // Stage 2: tighter end padding, wider slots (see pill width).
            .padding(horizontal = MaterialTheme.spacing.extraSmall)
            .selectableGroup(),
    ) {
        // The selected tab's pill and its content: a liquid-glass pill (stage 1) — translucent
        // secondaryContainer over the refracted content, never the solid lavender of stage 0.
        val colors = MaterialTheme.colorScheme
        val selectedColors = GlassCanonical.selectedTint(colors) to colors.onSecondaryContainer
        // Made again when the first tab is selected, at a start: its icon, indicator and color are there at once, with
        // nothing shown before to come from, and its icon draws no offscreen layer for a fade.
        key(shownSelected != null) {
            // The tabs' one progress: a single Animatable on the glass slide spring,
            // lerping every tab's selection fraction from where it stood when the
            // selection changed to 1 for the new tab and 0 for the rest. Indicator
            // width and alpha, icon crossfade, label reveal and content colour are all
            // lerps of that fraction — one clock for the whole bar, where each element
            // used to run its own copy of the spring. Only the leaving and arriving
            // tabs move, and interrupting snapshots the fractions as they stand, so
            // nothing jumps. Frozen with shownSelected while a page moves.
            val initialIndex = shownSelected?.let { TopLevelDestination.entries.indexOf(it) } ?: 0
            val startFractions =
                remember {
                    mutableStateListOf<Float>().apply {
                        addAll(List(TopLevelDestination.entries.size) { if (it == initialIndex) 1f else 0f })
                    }
                }
            var targetIndex by remember { mutableIntStateOf(initialIndex) }
            val selection = remember { Animatable(1f) }
            fun fractionNow(index: Int): Float =
                startFractions[index] +
                    ((if (index == targetIndex) 1f else 0f) - startFractions[index]) * selection.value
            LaunchedEffect(shownSelected) {
                val target = shownSelected?.let { TopLevelDestination.entries.indexOf(it) } ?: -1
                if (target >= 0 && target != targetIndex) {
                    for (index in startFractions.indices) startFractions[index] = fractionNow(index)
                    targetIndex = target
                    selection.snapTo(0f)
                    selection.animateTo(1f, glassSlideSpec())
                }
            }
            TopLevelDestination.entries.forEachIndexed { index, destination ->
                val isSelected = destination == shownSelected
                AccountMenuAnchor(
                    menu = accountMenu?.state?.takeIf { destination == TopLevelDestination.Settings },
                    onSwitch = { accountMenu?.onSwitch?.invoke(it) },
                    onAdd = { accountMenu?.onAdd?.invoke() },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                ) { trigger ->
                    NavigationTab(
                        destination = destination,
                        selected = isSelected,
                        selectionFraction = { fractionNow(index) },
                        selectedColors = selectedColors,
                        enabled = touchable,
                        onClick = { onSelect(destination) },
                        modifier = Modifier.fillMaxSize().then(trigger),
                    )
                }
            }
        }
    }
}

/**
 * One tab: a pill-shaped `Role.Tab` in [selectedColors] (pill, content). Everything that
 * marks it selected — the indicator's width and alpha, the filled icon's crossfade, the
 * label's reveal ([revealHorizontally]) and the content colour — is a lerp of
 * [selectionFraction], the bar's one selection progress read in the draw and layout
 * phases, so none of them recomposes and none runs a clock of its own.
 */
@Composable
private fun NavigationTab(
    destination: TopLevelDestination,
    selected: Boolean,
    selectionFraction: () -> Float,
    selectedColors: Pair<Color, Color>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val spacing = MaterialTheme.spacing
    val label = stringResource(destination.label)
    val (indicatorColor, selectedContent) = selectedColors
    val unselectedContent = LocalContentColor.current
    val contentColor =
        remember(selectionFraction, selectedContent, unselectedContent) {
            ColorProducer { lerp(unselectedContent, selectedContent, selectionFraction().coerceIn(0f, 1f)) }
        }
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
                    enabled = enabled,
                    onClick = onClick,
                    role = Role.Tab,
                    interactionSource = interactionSource,
                    indication = null,
                ).clip(CircleShape)
                .indication(interactionSource, ripple()),
    ) {
        // The selected indicator as real liquid glass (stage 1): it refracts the content behind
        // the bar with a highlight edge, translucent so text bends through it. Its width and
        // alpha are the selection fraction, scaling from the tab's center.
        // matchParentSize, never fillMaxSize: fillMaxSize made the first tab measure
        // as wide as the whole bar, squeezing the other tabs out of existence
        // (stage 1.1 screenshot: only the selected Chats capsule remained).
        Box(
            Modifier
                .matchParentSize()
                .padding(vertical = spacing.small, horizontal = 2.dp)
                .graphicsLayer {
                    // The spring may overshoot: the pill stretches with it, its alpha does not.
                    val fraction = selectionFraction()
                    scaleX = fraction.coerceAtLeast(0f)
                    alpha = fraction.coerceIn(0f, 1f)
                }.clip(CircleShape)
                .liquidGlass(shape = CircleShape, tint = indicatorColor, sampleBackdrop = true, compactSample = false),
        )
        Row(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = spacing.extraSmall),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            TabIcon(destination, selectionFraction, contentColor)
            // The label is always composed and revealed by the selection fraction, so it
            // grows and fades with the indicator instead of popping in beside it; at
            // fraction 0 it takes no width and names the tab for screen readers.
            Row(
                modifier =
                    Modifier
                        .revealHorizontally { selectionFraction().coerceIn(0f, 1f) }
                        .graphicsLayer { alpha = selectionFraction().coerceIn(0f, 1f) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(Modifier.width(spacing.extraSmall))
                val typography = MaterialTheme.typography
                Text(
                    text = label,
                    color = contentColor,
                    style = typography.labelLargeEmphasized,
                    maxLines = 1,
                    softWrap = false,
                    // Fixed slot: the label shrinks to fit large font scales
                    // instead of widening the tab. Stage 2: capped at 13 sp so
                    // icon+label centre in the slot instead of hugging its edge.
                    autoSize = TextAutoSize.StepBased(
                        minFontSize = 9.sp,
                        maxFontSize = 13.sp,
                    ),
                )
            }
        }
    }
}

/**
 * The tab's icon: the filled and outlined forms crossfade by the selection fraction in
 * the draw phase, so the icon changes with the indicator instead of flipping beside it.
 * The label beside it names the tab, so neither form carries a description.
 */
@Composable
private fun TabIcon(
    destination: TopLevelDestination,
    selectionFraction: () -> Float,
    contentColor: ColorProducer,
) {
    Box(Modifier.size(22.dp)) {
        val unselectedPainter = painterResource(destination.unselectedIcon)
        Icon(
            modifier =
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = 1f - selectionFraction().coerceIn(0f, 1f) },
            painter = remember(unselectedPainter, contentColor) { TintedPainter(unselectedPainter, contentColor) },
            contentDescription = null,
            tint = Color.Unspecified,
        )
        val selectedPainter = painterResource(destination.selectedIcon)
        Icon(
            modifier =
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = selectionFraction().coerceIn(0f, 1f) },
            painter = remember(selectedPainter, contentColor) { TintedPainter(selectedPainter, contentColor) },
            contentDescription = null,
            tint = Color.Unspecified,
        )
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

@PingogramPreviews
@Composable
private fun PingogramNavigationBarPreview() {
    PingogramPreview {
        PingogramNavigationBar(selected = TopLevelDestination.Chats, onSelect = {})
    }
}
