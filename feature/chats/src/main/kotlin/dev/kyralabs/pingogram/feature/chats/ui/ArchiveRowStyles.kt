package dev.kyralabs.pingogram.feature.chats.ui

import android.content.res.Resources
import android.icu.text.ListFormatter
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialBadge as Badge
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialListItem as ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import dev.kyralabs.pingogram.core.domain.model.ArchiveRowStyle
import dev.kyralabs.pingogram.core.ui.component.Avatar
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.text.userContent
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.feature.chats.R
import dev.kyralabs.pingogram.feature.chats.ui.preview.ChatListPreviewData
import dev.kyralabs.pingogram.core.ui.R as UiR
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.glass.canonicalGlass

/**
 * The row's menu for screen readers, as its long press offers it: "Hide from chat list". The row is always compact
 * (`docs/DESIGN_SYSTEM.md` §13.3), so it offers no other style.
 */
internal fun styleActions(
    resources: Resources,
    onStyle: (ArchiveRowStyle) -> Unit,
): List<CustomAccessibilityAction> =
    ArchiveMenuItems.map { item ->
        CustomAccessibilityAction(resources.getString(item.label)) {
            onStyle(item.style)
            true
        }
    }

/** An entry of the archive row's menu: what it is called, its symbol and the style it shows the row in. */
private class ArchiveMenuItem(
    @param:StringRes val label: Int,
    @param:DrawableRes val icon: Int,
    val style: ArchiveRowStyle,
)

/** "Hide from chat list", the menu's one item (owner decision 2026-11-16). */
private val ArchiveMenuItems =
    listOf(ArchiveMenuItem(R.string.chat_list_archive_row_hide, UiR.drawable.ic_visibility_off, ArchiveRowStyle.Hidden))

/** The archive row's menu, an expressive [DropdownMenuPopup] of one group ([ArchiveMenuItems]). */
@Composable
internal fun ArchiveRowMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onStyle: (ArchiveRowStyle) -> Unit,
) {
    DropdownMenuPopup(expanded = expanded, onDismissRequest = onDismiss) {
        val items = ArchiveMenuItems
        DropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 0, count = 1), modifier = Modifier.canonicalGlass(shape = RoundedCornerShape(24.dp), tint = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f), sampleBackdrop = false), containerColor = Color.Transparent) {
            items.forEachIndexed { index, item ->
                DropdownMenuItem(
                    onClick = { onStyle(item.style) },
                    text = { Text(stringResource(item.label)) },
                    shape = MenuDefaults.itemShape(index, items.size).shape,
                    leadingIcon = { Icon(painter = painterResource(item.icon), contentDescription = null) },
                )
            }
        }
    }
}

/**
 * The archive row's swipe: a [SwipeToDismissBox] that hides the row ([onHide]) when swiped away either way (mirrored
 * in right-to-left layouts), revealing "Hide" on `secondaryContainer` as the chats' swipes reveal their actions
 * ([SwipeBackground]), with a `TextHandleMove` haptic at the threshold and a `Confirm` haptic on Android 14 and later
 * as it hides. The row then leaves the list, and "Undo" on the snackbar brings it back at rest: its swipe state is
 * not saved. Without [onHide] (selection mode), or while swiping changes the folder ([ChatSwipes.changesFolder]), it
 * does not move. [content] is told while the row is away from its place, to show its container.
 */
@Composable
internal fun ArchiveRowSwipe(
    onHide: (() -> Unit)?,
    modifier: Modifier = Modifier,
    content: @Composable (dragged: Boolean) -> Unit,
) {
    val swipe = rememberRowSwipe()
    val state = swipe.state
    val iconSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val haptics by rememberUpdatedState(LocalHapticFeedback.current)
    val currentOnHide by rememberUpdatedState(onHide)
    // One instance for the row's life, so one swipe hides it once (see ChatRow's rememberOnSwiped).
    val onDismiss =
        remember(state) {
            { direction: SwipeToDismissBoxValue ->
                if (direction != SwipeToDismissBoxValue.Settled) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    }
                    currentOnHide?.invoke()
                }
            }
        }
    SwipeToDismissBox(
        state = state,
        backgroundContent = {
            SwipeBackground(swipe, HideReveal, HideReveal, SwipeFeedback(swipe.threshold, iconSpec))
        },
        modifier = modifier,
        gesturesEnabled = onHide != null && !LocalChatSwipes.current.changesFolder,
        onDismiss = onDismiss,
    ) { content(swipe.swiping) }
}

/** What swiping the archive row reveals on either side. */
private val HideReveal =
    SwipeReveal(UiR.drawable.ic_visibility_off, R.string.chat_list_archive_row_swipe_hide, SwipeTone.Secondary)
