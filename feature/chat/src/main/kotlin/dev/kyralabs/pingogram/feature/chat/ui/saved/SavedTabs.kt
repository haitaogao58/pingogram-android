package dev.kyralabs.pingogram.feature.chat.ui.saved

import dev.kyralabs.pingogram.core.ui.glass.GlassCanonical

import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Transition
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import dev.kyralabs.pingogram.core.ui.component.GrowingVisibility
import dev.kyralabs.pingogram.core.ui.component.fadingEdges
import dev.kyralabs.pingogram.core.ui.component.rememberTabScroll
import dev.kyralabs.pingogram.core.ui.component.windowMargin
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.text.resolve
import dev.kyralabs.pingogram.core.ui.text.userContent
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.core.ui.trace.MarkWhen
import dev.kyralabs.pingogram.core.ui.trace.OpenChatTrace
import dev.kyralabs.pingogram.core.ui.transition.LocalCoverEntering
import dev.kyralabs.pingogram.core.ui.transition.rememberEnterSettled
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.chatGlass
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first

/**
 * What the conversation shows below its top bar, on the bar's `surfaceContainer`: Saved Messages' tabs
 * ([SavedTabs]); null elsewhere. A slot rather than a part of the conversation's state, as only Saved Messages has
 * them and its tabs outlive the conversation each of them shows. Only the top bar reads it.
 */
internal val LocalConversationTabs = compositionLocalOf<(@Composable () -> Unit)?> { null }

/**
 * Saved Messages' tabs (`docs/DESIGN_SYSTEM.md` §6 "Saved Messages tabs"): "All" and the chats the user saved
 * messages from, as the chat list's folder tabs, a connected [ButtonGroup] of [ToggleButton]s in a horizontal scroll
 * that brings the selected tab into view and fades at its edges, so the group never overflows into its menu. Names of
 * chats are user content; the selected label `labelLargeEmphasized`, unchecked buttons on `surfaceContainerHighest`, a
 * step above the bar. Screen readers hear tabs. [onNearEnd] asks for more topics as the row nears its end. Its first
 * frame composes only the tabs that can fill the row ([rememberComposedTabs]), not a whole page of topics.
 */
@Composable
internal fun SavedTabs(
    state: SavedTabsUiState,
    onSelect: (Long?) -> Unit,
    onNearEnd: () -> Unit,
    modifier: Modifier = Modifier,
    margin: Dp = windowMargin(),
) {
    val tabs = state.tabs
    // Liquid glass (stage 2): transparent containers over a glass surface per tab.
    val colors =
        ToggleButtonDefaults.colors(
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
            checkedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
        )
    val selectedIndex = tabs.indexOfFirst { it.topicId == state.selectedTopicId }
    val composed = rememberComposedTabs(tabs.size, selectedIndex)
    val labels = List(composed) { tabs[it].title.resolve() }
    val scroll = rememberTabScroll(tabs.size, selectedIndex, margin)
    NearEndEffect(scroll.state, allComposed = composed == tabs.size, onNearEnd)
    ButtonGroup(
        // Never measured: the group always fits in its scroll.
        overflowIndicator = {},
        modifier =
            modifier
                .fillMaxWidth()
                .fadingEdges(scroll.state)
                .horizontalScroll(scroll.state)
                .selectableGroup()
                // A 48 dp row: the buttons' touch targets, 4 dp above and below their 40 dp containers.
                .padding(horizontal = margin),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (index in 0 until composed) {
            val tab = tabs[index]
            val selected = tab.topicId == state.selectedTopicId
            customItem(
                buttonGroupContent = {
                    val interactionSource = remember { MutableInteractionSource() }
                    ToggleButton(
                        checked = selected,
                        onCheckedChange = { onSelect(tab.topicId) },
                        modifier =
                            Modifier
                                .chatGlass(
                                    shape = connectedShapes(index, tabs.lastIndex).shape,
                                    tint =
                                        if (selected) {
                                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = GlassCanonical.SELECTED_TINT_ALPHA)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = GlassCanonical.SURFACE_TINT_ALPHA)
                                        },
                                    refractionScale = 0.6f,
                                ).animateWidth(interactionSource)
                                .onPlaced { scroll.buttonBounds[index] = it.boundsInParent() }
                                .semantics { role = Role.Tab }
                                .then(if (tab.topicId == null) Modifier.testTag(SAVED_TAB_ALL_TEST_TAG) else Modifier),
                        shapes = connectedShapes(index, tabs.lastIndex),
                        colors = colors,
                        interactionSource = interactionSource,
                    ) {
                        val typography = MaterialTheme.typography
                        val style = if (selected) typography.labelLargeEmphasized else typography.labelLarge
                        Text(text = labels[index], maxLines = 1, style = style.userContent)
                    }
                },
                menuContent = { menu ->
                    DropdownMenuItem(
                        text = { Text(labels[index]) },
                        onClick = {
                            onSelect(tab.topicId)
                            menu.dismiss()
                        },
                    )
                },
            )
        }
    }
}

/**
 * How many of [tabCount] tabs to compose, from the first: in the first frame enough to fill the row however short
 * their labels, past the selected one ([selectedIndex]), so the tabs' frame holds a screen of them rather than a page
 * of topics; the rest a row's worth per frame once the conversation is in, so they take none of the way in's frames.
 */
@Composable
private fun rememberComposedTabs(
    tabCount: Int,
    selectedIndex: Int,
): Int {
    val batch = rowFillingTabs()
    var grown by remember { mutableIntStateOf(0) }
    val composed = minOf(tabCount, maxOf(batch, selectedIndex + 2, grown))
    val latest by rememberUpdatedState(composed)
    val settled = rememberEnterSettled()
    val entering = LocalCoverEntering.current
    LaunchedEffect(settled, tabCount, batch) {
        if (!settled) return@LaunchedEffect
        snapshotFlow { entering() }.first { !it }
        while (latest < tabCount) {
            withFrameNanos { grown = latest + minOf(batch, tabCount - latest) }
        }
    }
    return composed
}

/**
 * Tabs enough to fill a row as wide as the window and run past its end, each at its narrowest: an empty label, only
 * the button's padding and the group's space. Every tab, where the window's width is not known.
 */
@Composable
private fun rowFillingTabs(): Int {
    val window = LocalWindowInfo.current.containerSize.width
    val padding = ToggleButtonDefaults.contentPaddingFor(ToggleButtonDefaults.MinHeight)
    val narrowest =
        with(LocalDensity.current) {
            val start = padding.calculateStartPadding(LayoutDirection.Ltr)
            val end = padding.calculateEndPadding(LayoutDirection.Ltr)
            (start + end + ButtonGroupDefaults.ConnectedSpaceBetween).roundToPx()
        }
    return if (window > 0 && narrowest > 0) window / narrowest + 2 else Int.MAX_VALUE
}

/** Calls [onNearEnd] whenever the row, every tab of it composed ([allComposed]), comes within a screen of its end. */
@Composable
private fun NearEndEffect(
    state: ScrollState,
    allComposed: Boolean,
    onNearEnd: () -> Unit,
) {
    val nearEnd by rememberUpdatedState(onNearEnd)
    val complete by rememberUpdatedState(allComposed)
    LaunchedEffect(state) {
        snapshotFlow { complete && state.maxValue - state.value < state.viewportSize }
            .distinctUntilChanged()
            .filter { it }
            .collect { nearEnd() }
    }
}

@Composable
private fun connectedShapes(
    index: Int,
    lastIndex: Int,
): ToggleButtonShapes =
    when (index) {
        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
        lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
    }

@PingogramPreviews
@Composable
private fun SavedTabsPreview() {
    PingogramPreview {
        SavedTabs(
            state =
                SavedTabsUiState(
                    tabs =
                        persistentListOf(
                            SavedTab(null, UiText.resource(R.string.saved_tab_all)),
                            SavedTab(PREVIEW_MY_NOTES, UiText.resource(R.string.saved_tab_my_notes)),
                            SavedTab(PREVIEW_CHANNEL, UiText.Plain("Android Developers")),
                            SavedTab(PREVIEW_ADA, UiText.Plain("Ada Lovelace")),
                            SavedTab(PREVIEW_HIDDEN, UiText.resource(R.string.saved_tab_author_hidden)),
                        ),
                    selectedTopicId = PREVIEW_CHANNEL,
                ),
            onSelect = {},
            onNearEnd = {},
            modifier = Modifier.padding(vertical = MaterialTheme.spacing.small),
        )
    }
}

private const val PREVIEW_MY_NOTES = 1L
private const val PREVIEW_CHANNEL = 2L
private const val PREVIEW_ADA = 3L
private const val PREVIEW_HIDDEN = 4L

/**
 * The tabs below the conversation's top bar ([tabs], null for none): they grow in on the default spatial spring when
 * they first come (once the topics load) and shrink away as they go, the last tabs showing meanwhile.
 */
@Composable
internal fun ConversationTabsSlot(tabs: (@Composable () -> Unit)?) {
    // Kept, not state, so keeping them recomposes nothing.
    val last = remember { arrayOfNulls<@Composable () -> Unit>(1) }
    if (tabs != null) last[0] = tabs
    MarkWhen(OpenChatTrace.SAVED_TABS_FIRST, tabs != null)
    GrowingVisibility(visible = tabs != null) {
        TracedGrow(transition)
        last[0]?.invoke()
    }
}

/** Traces the tabs' growing in ([OpenChatTrace.SAVED_TABS_GROW]) from their first frame until [transition] settles. */
@Composable
private fun TracedGrow(transition: Transition<EnterExitState>) {
    LaunchedEffect(transition) {
        OpenChatTrace.beginStep(OpenChatTrace.SAVED_TABS_GROW)
        try {
            snapshotFlow { transition.currentState == EnterExitState.Visible }.first { it }
        } finally {
            OpenChatTrace.endStep(OpenChatTrace.SAVED_TABS_GROW)
        }
    }
}

/** The "All" tab, which the Baseline Profile's journeys pick first (benchmark's SavedJourneys.kt). */
private const val SAVED_TAB_ALL_TEST_TAG = "saved_tab_all"
