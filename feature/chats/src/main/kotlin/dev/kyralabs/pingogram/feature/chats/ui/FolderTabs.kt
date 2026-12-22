package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.material3.MenuDefaults

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButtonColors
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.domain.repository.FolderTabStyle
import dev.kyralabs.pingogram.core.ui.R as UiR
import dev.kyralabs.pingogram.core.ui.component.folderIconDrawable
import dev.kyralabs.pingogram.core.ui.component.rememberTabScroll
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialBadge as Badge
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialToggleButton as ToggleButton
import dev.kyralabs.pingogram.core.ui.glass.GlassSampling
import dev.kyralabs.pingogram.core.ui.glass.GlassSprings
import dev.kyralabs.pingogram.core.ui.glass.GlassTint
import dev.kyralabs.pingogram.core.ui.glass.canonicalGlass
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.theme.growInHorizontally
import dev.kyralabs.pingogram.core.ui.theme.popIn
import dev.kyralabs.pingogram.core.ui.theme.popOut
import dev.kyralabs.pingogram.core.ui.theme.shrinkOutHorizontally
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chats.R
import dev.kyralabs.pingogram.feature.chats.ui.preview.ChatListPreviewData
import kotlinx.collections.immutable.ImmutableList

/**
 * The folder tabs (`REQUIREMENTS.md` FR-L3, `docs/DESIGN_SYSTEM.md` §6, §13.3; owner decision 2026-11-13): one floating
 * bar over the top of the chat list's sheet, a full pill on `surfaceContainerHigh` with the floating navigation bar's
 * elevation, as wide as its chips and never wider than the sheet. Inside it "All chats" and the user's folders, each
 * with the number of its unread unmuted chats: [ToggleButton] chips in a [ButtonGroup] that scrolls sideways, whatever
 * their number, fading at the bar's edges, `spacing.extraSmall` around them.
 *
 * A long press on a tab (or a right click) opens its menu below it ([FolderTabMenuAnchor]): "Edit folder" ("Edit
 * folders" on "All chats") where [onEditFolder] is given, and "Mark all as read" ([onMarkAllAsRead]) while any of
 * its chats is unread; screen readers get the same as the tab's custom actions. A tab with neither has no menu.
 * The selected chip is a tinted pill with its count in an inverted badge, the others without a container, their
 * labels in `onSurfaceVariant` with a `primary` badge ([folderButtonColors], [chipShapes]). With [onEditFolder], "Edit
 * folders" ([EditFoldersButton]) ends the bar, inside it, opening the folder settings (null), unless Appearance → Chat
 * list turned the button off ([ChatSwipes.editFoldersButton]); the tabs' menus keep it.
 *
 * @param selectedFolderId the folder shown; null for "All chats".
 * @param onSelect called with the folder's id, or null for "All chats".
 * @param enabled false disables every tab and its menu, e.g. in selection mode.
 * @param onMarkAllAsRead called with the folder's id, or null for "All chats".
 * @param onEditFolder called with the folder's id, or null for "All chats"; null leaves "Edit folder" out.
 */
@Suppress("LongParameterList") // The tabs and their selection, and their menu's two actions.
@Composable
internal fun FolderTabs(
    tabs: ImmutableList<FolderTab>,
    selectedFolderId: Int?,
    onSelect: (Int?) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onMarkAllAsRead: (Int?) -> Unit = {},
    onEditFolder: ((Int?) -> Unit)? = null,
) {
    val menu = remember { FolderTabMenuState() }
    val canEditFolders = onEditFolder != null
    val onAction: (FolderTab, FolderTabAction) -> Unit = { tab, action ->
        when (action) {
            FolderTabAction.EditFolder -> onEditFolder?.invoke(tab.folderId)
            FolderTabAction.MarkAllAsRead -> onMarkAllAsRead(tab.folderId)
        }
    }
    val haptics = LocalHapticFeedback.current
    val resources = LocalResources.current
    // One instance while nothing it holds changes, so the tabs skip when the list's body composes again.
    val tabMenu =
        remember(menu, canEditFolders, enabled, haptics, resources, onAction) {
            TabMenu(menu, canEditFolders, enabled, haptics, resources, onAction)
        }
    // Stage 1: a liquid-glass capsule (was a solid surfaceContainerHigh pill, too flat in the
    // owner's screenshot) — thin tint, sampled backdrop, highlight edge; the chips'
    // containers are taller (48 dp) so the bar reads as a capsule, not a strip.
    Box(
        modifier =
            modifier
                .clip(CircleShape)
                // Stage 4.3: the bar's 0.05 Surface tint over pale rows
                // left the shell invisible and its labels low-contrast
                // (owner recording). The shell takes the TopBar veil
                // role (surface at 0.35) so row text refracting behind
                // it is muted and labels read; still no grey edge, the
                // outline is refraction + rim + bottom shade.
                .canonicalGlass(
                    shape = CircleShape,
                    tint = GlassTint.TopBar,
                    sampling = GlassSampling.Half,
                    elevationHint = 1f,
                ),
    ) {
        Row(
            modifier =
                Modifier.padding(horizontal = MaterialTheme.spacing.extraSmall, vertical = MaterialTheme.spacing.extraSmall),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // As wide as its chips, or the room left beside "Edit folders", then scrolling.
            // Stage 4.5: fill=true so the scroll viewport shrinks
            // beside Edit-folders instead of sliding under it
            // ("Personal" was covered/truncated by the button).
            Box(Modifier.weight(1f).folderTabMenuContainer(menu)) {
                FolderButtonGroup(tabs, selectedFolderId, onSelect, tabMenu)
                if (enabled) FolderTabMenuAnchor(menu, tabs, canEditFolders, onAction)
            }
            if (onEditFolder != null && LocalChatSwipes.current.editFoldersButton) {
                EditFoldersButton(onClick = { onEditFolder(null) }, enabled = enabled)
            }
        }
    }
}

/**
 * The tabs as a [ButtonGroup] of chips with Material 3 Expressive's press physics: a pressed button grows and
 * squeezes its neighbours (`animateWidth`, on the motion scheme's fast spatial spring), and the chips' shapes morph
 * on press and to a pill when checked ([chipShapes]). The selected folder's label is `labelLargeEmphasized`, the
 * others `labelLarge`.
 *
 * In a horizontal scroll the group is measured with an unbounded width, so every button fits: its overflow menu,
 * which would hide folders and their unread counts, never shows (material3 1.5.0-beta01 overflows only past the
 * maximum width). A press shares the width out anew without changing its sum, so the scroll stays put. Each tab still
 * has a menu entry, should the group overflow after all. With animations off (reduced motion) the press and the
 * shapes change at once.
 *
 * The selected tab is always in view ([rememberTabScroll]).
 */
@Composable
private fun FolderButtonGroup(
    tabs: ImmutableList<FolderTab>,
    selectedFolderId: Int?,
    onSelect: (Int?) -> Unit,
    tabMenu: TabMenu,
) {
    val enabled = tabMenu.enabled
    val colors = folderButtonColors()
    val labels = tabs.map { it.label() }
    val swipes = LocalChatSwipes.current
    val descriptions = tabs.map { tabDescription(it, swipes) }
    val scroll =
        rememberTabScroll(
            tabs.size,
            selectedIndex = tabs.indexOfFirst { it.folderId == selectedFolderId },
            margin = MaterialTheme.spacing.small,
        )
    ButtonGroup(
        // Never measured: the group always fits in its scroll.
        overflowIndicator = {},
        modifier =
            Modifier
                .horizontalScroll(scroll.state)
                .selectableGroup(),
        // The chips have no container but the selected one's: the gap the design keeps between their labels.
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEachIndexed { index, tab ->
            val selected = tab.folderId == selectedFolderId
            customItem(
                buttonGroupContent = {
                    val interactionSource = remember { MutableInteractionSource() }
                    FolderButton(
                        tab = tab,
                        label = labels[index],
                        description = descriptions[index],
                        selected = selected,
                        onSelect = onSelect,
                        enabled = enabled,
                        shapes = chipShapes(),
                        colors = colors,
                        interactionSource = interactionSource,
                        modifier =
                            Modifier
                                .animateWidth(interactionSource)
                                .onPlaced { scroll.buttonBounds[index] = it.boundsInParent() }
                                .tabMenu(tabMenu, tab, index),
                    )
                },
                menuContent = { menu ->
                    DropdownMenuItem(
                        text = { Text(descriptions[index]) },
                        onClick = {
                            onSelect(tab.folderId)
                            menu.dismiss()
                        },
                        enabled = enabled,
                        colors = MenuDefaults.itemColors().copy(containerColor = Color.Transparent, disabledContainerColor = Color.Transparent),
                    )
                },
            )
        }
    }
}

/** One tab of [FolderButtonGroup]: its [FolderToggleButton], one tab for screen readers. */
@Suppress("LongParameterList") // The tab, its texts and state, and the group's shapes, colors and interactions.
@Composable
private fun FolderButton(
    tab: FolderTab,
    label: String,
    description: String,
    selected: Boolean,
    onSelect: (Int?) -> Unit,
    enabled: Boolean,
    shapes: ToggleButtonShapes,
    colors: ToggleButtonColors,
    interactionSource: MutableInteractionSource,
    modifier: Modifier = Modifier,
) {
    // Tabs rather than check boxes, one always selected (Material's single-select button group sample): screen readers
    // hear a selected tab, without the toggle button's checked state, which TalkBack would read as "Tab, checked".
    // Stage 4.2b: no resting scale difference between selected and
    // unselected chips (the old 0.92 unselected shrink scaled the whole
    // container, label included, and read as a cheap pop). The only
    // scale left is the press squash to 0.97, like every glass button.
    val pressed by interactionSource.collectIsPressedAsState()
    val pop by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = GlassSprings.press,
        label = "folderPress",
    )
    Box(
        modifier =
            modifier
                .graphicsLayer { scaleX = pop; scaleY = pop }
                .then(
                    if (selected) {
                        Modifier
                            .clip(CircleShape)
                            .canonicalGlass(
                                shape = CircleShape,
                                // SelectedStrong (stage 4.3): the bar
                                // indicator's Selected 0.32 over the
                                // now-veiled shell read washed out; the
                                // deeper role keeps the checked chip and
                                // its label legible. Half tier, bottom
                                // shade, single rim, no double edge.
                                tint = GlassTint.SelectedStrong,
                                // Stage 4.5: Fallback, not Half — the
                                // shell already refracts the list at
                                // Half; a second sampled lens inside it
                                // doubled dispersion at the chip seam
                                // (rainbow X artifact, owner screenshot).
                                sampling = GlassSampling.Fallback,
                                elevationHint = 1f,
                            )
                    } else {
                        Modifier
                    },
                ).clearAndSetSemantics {
                role = Role.Tab
                contentDescription = description
                this.selected = selected
                if (enabled) {
                    onClick {
                        onSelect(tab.folderId)
                        true
                    }
                } else {
                    disabled()
                }
            },
        propagateMinConstraints = true,
    ) {
        FolderToggleButton(tab, label, selected, onSelect, enabled, shapes, colors, interactionSource)
    }
}

/**
 * The button of a [FolderButton], as Appearance → Chat list → "Folder tabs" asks ([ChatSwipes.folderTabStyle]): its
 * label, its icon before its label, or its icon alone, and its unread count in a badge unless "Unread counters" is off
 * ([ChatSwipes.folderCounters]). With icons alone the selected
 * tab still shows its name, as a tab's long press opens its menu rather than a tooltip, and the others carry their
 * count on the icon ([BadgedBox]); screen readers hear every tab's name ([FolderButton]).
 */
@Suppress("LongParameterList") // The tab, its label and state, and the group's shapes, colors and interactions.
@Composable
private fun FolderToggleButton(
    tab: FolderTab,
    label: String,
    selected: Boolean,
    onSelect: (Int?) -> Unit,
    enabled: Boolean,
    shapes: ToggleButtonShapes,
    colors: ToggleButtonColors,
    interactionSource: MutableInteractionSource,
) {
    val swipes = LocalChatSwipes.current
    val style = swipes.folderTabStyle
    val unread = tab.shownUnreadCount(swipes)
    ToggleButton(
        checked = selected,
        onCheckedChange = { onSelect(tab.folderId) },
        modifier = Modifier.height(36.dp), // stage2.2: slimmer bar (screenshot oversized)
        enabled = enabled,
        shapes = shapes,
        colors = colors,
        interactionSource = interactionSource,
        // Stage 6.7: the shell and the selected indicator drawn by
        // FolderButton are the glass; the toggle wrapper's own pill
        // stacked a second SelectedStrong over the indicator and a
        // white Surface pill under unselected labels (dark theme:
        // white label on white pill, thick grey shell frame).
        glassEnabled = false,
    ) {
        val showsLabel = style != FolderTabStyle.Icon || selected
        val badge = tabBadgeColors(selected, colors)
        if (style != FolderTabStyle.Text) {
            if (showsLabel) {
                TabIcon(tab)
            } else {
                BadgedBox(badge = { TabBadge(unread, badge.first, badge.second, inline = false) }) { TabIcon(tab) }
            }
        }
        if (showsLabel) {
            if (style != FolderTabStyle.Text) {
                Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(ToggleButtonDefaults.MinHeight)))
            }
            val typography = MaterialTheme.typography
            Text(
                text = label,
                modifier = Modifier.clearAndSetSemantics {},
                maxLines = 1,
                style = if (selected) typography.labelMediumEmphasized else typography.labelMedium,
            )
            TabBadge(count = unread, containerColor = badge.first, contentColor = badge.second, inline = true)
        }
    }
}

/**
 * The folder's symbol (`core:ui`'s `folderIconDrawable`; "All chats" takes Telegram's "All", "Keyword alerts" the
 * keyword match bar's tag), decorative.
 */
@Composable
private fun TabIcon(tab: FolderTab) {
    val icon =
        when (tab) {
            is FolderTab.AllChats -> folderIconDrawable(ALL_CHATS_ICON)
            is FolderTab.Folder -> folderIconDrawable(tab.iconName)
            is FolderTab.KeywordAlerts -> UiR.drawable.ic_sell
        }
    Icon(
        painter = painterResource(icon),
        contentDescription = null,
        modifier = Modifier.size(ButtonDefaults.iconSizeFor(ToggleButtonDefaults.MinHeight)),
    )
}

/**
 * The badge's container and content colors. Stage 6.7 (owner: 选中哪个
 * 对话标签哪个数字消失): the selected pair used to invert the button
 * colours — `checkedContentColor to checkedContainerColor` — but the
 * checked container is transparent by design (the glass indicator pill
 * behind the button is the container), so the count rendered in
 * transparent over a pink empty pill. The badge keeps the unread pair
 * in both states: primary pill, onPrimary count, readable on the
 * selected indicator and on the shell alike.
 */
@Composable
@ReadOnlyComposable
private fun tabBadgeColors(
    selected: Boolean,
    colors: ToggleButtonColors,
): Pair<Color, Color> {
    val scheme = MaterialTheme.colorScheme
    return scheme.primary to scheme.onPrimary
}

/** TDLib's icon name of the main list, the "All chats" tab's symbol. */
private const val ALL_CHATS_ICON = "All"

/**
 * A tab's unread count, [inline] after its name or on its icon (audit MM-07): it pops in and out ([popIn], [popOut]),
 * beside the name with the tab's width growing and shrinking with it, and the count rolls ([RollingCount]). At rest
 * it is the badge alone, or nothing at 0 ([AnimatedOnChange]).
 */
@Composable
private fun TabBadge(
    count: Int,
    containerColor: Color,
    contentColor: Color,
    inline: Boolean,
) {
    val badge: @Composable (Int) -> Unit = { shown ->
        Badge(
            modifier = if (inline) Modifier.padding(start = MaterialTheme.spacing.small) else Modifier,
            containerColor = containerColor,
            contentColor = contentColor,
        ) { RollingCount(shown) { stringResource(R.string.chat_list_unread_count, it) } }
    }
    AnimatedOnChange(
        target = count,
        key = { it > 0 },
        animated = { transition ->
            val motion = MaterialTheme.motionScheme
            transition.AnimatedVisibility(
                visible = { it > 0 },
                // Beside the name the button's width follows the badge; on the icon it pops in place.
                enter = if (inline) growInHorizontally(motion) + popIn(motion) else popIn(motion),
                exit = if (inline) shrinkOutHorizontally(motion) + popOut(motion) else popOut(motion),
            ) { badge(if (transition.targetState > 0) transition.targetState else transition.currentState) }
        },
    ) { if (it > 0) badge(it) }
}

@Composable
@ReadOnlyComposable
private fun FolderTab.label(): String =
    when (this) {
        is FolderTab.AllChats -> stringResource(R.string.chat_list_all_chats)
        is FolderTab.Folder -> title
        is FolderTab.KeywordAlerts -> stringResource(R.string.chat_list_keyword_alerts)
    }

/** "Work, 2 unread chats" for screen readers; the name alone without a count or with counters off. */
@Composable
@ReadOnlyComposable
private fun tabDescription(
    tab: FolderTab,
    swipes: ChatSwipes,
): String {
    val label = tab.label()
    val count = tab.shownUnreadCount(swipes)
    if (count == 0) return label
    val unread = LocalResources.current.getQuantityString(R.plurals.chat_list_a11y_unread_chats, count, count)
    return stringResource(R.string.chat_list_a11y_tab, label, unread)
}

@PingogramPreviews
@Composable
private fun FolderTabsPreview() {
    PingogramPreview {
        FolderTabs(tabs = ChatListPreviewData.folders, selectedFolderId = 1, onSelect = {})
    }
}
