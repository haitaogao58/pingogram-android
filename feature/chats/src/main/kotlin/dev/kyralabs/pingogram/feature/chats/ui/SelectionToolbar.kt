package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialPlainTooltip as PlainTooltip
import dev.kyralabs.pingogram.core.ui.glass.GlassToolbarIconButton
import dev.kyralabs.pingogram.core.ui.glass.glassToolbarPill
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.theme.predictiveBackScale
import dev.kyralabs.pingogram.core.ui.theme.toolbarSlideSpec
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/**
 * The selection toolbar (`REQUIREMENTS.md` FR-L8, `docs/DESIGN_SYSTEM.md` §6): a liquid-glass pill
 * ([glassToolbarPill], stage 4.1 — it refracts the chat rows behind it, where the vibrant opaque
 * container read as a mask) with one icon button per action on the selected chats, named by its
 * label for screen readers and in a [PlainTooltip] on a long press or hover. Six buttons (stage 7.3 added add-to-folder) fit the
 * narrowest phones at any font scale, as icons do not grow with it. Delete keeps its `error` colour.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SelectionToolbar(
    actions: ImmutableList<ChatRowAction>,
    onAction: (ChatRowAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    HorizontalFloatingToolbar(
        expanded = true,
        modifier = modifier.glassToolbarPill(),
        colors =
            FloatingToolbarDefaults.vibrantFloatingToolbarColors(
                toolbarContainerColor = Color.Transparent,
                toolbarContentColor = MaterialTheme.colorScheme.onSurface,
            ),
    ) {
        actions.forEach { action ->
            val label = stringResource(action.label)
            TooltipBox(
                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                tooltip = { PlainTooltip { Text(label) } },
                state = rememberTooltipState(),
            ) {
                GlassToolbarIconButton(
                    onClick = { onAction(action) },
                    contentColor =
                        if (action == ChatRowAction.Delete) {
                            MaterialTheme.colorScheme.error
                        } else {
                            Color.Unspecified
                        },
                ) {
                    Icon(painter = painterResource(action.icon), contentDescription = label)
                }
            }
        }
    }
}

/**
 * Where the selection toolbar floats: at the bottom center, where the floating navigation bar is in compact windows
 * (which hides meanwhile), at the bottom of the list on larger ones. It slides in and out on the one page clock
 * ([toolbarSlideSpec], stage 4.1b — a local spring rising 24 dp with a short fade, where the page-clock
 * slide read stiff for a micro-interaction), and
 * shrinks with a predictive back gesture ([backProgress], 0 to 1) that leaves selection mode.
 */
@Composable
internal fun SelectionToolbarHost(
    selection: ChatSelection?,
    backProgress: () -> Float,
    onAction: (ChatRowAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val risePx = with(LocalDensity.current) { 24.dp.roundToPx() }
    AnimatedContent(
        // The toolbar changes its actions in place; only entering and leaving selection mode animates.
        targetState = selection?.actions,
        modifier =
            modifier
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = FloatingToolbarDefaults.ScreenOffset)
                .predictiveBackScale(backProgress),
        transitionSpec = {
            slideInVertically(toolbarSlideSpec) { risePx } + fadeIn(tween(160)) togetherWith
                slideOutVertically(toolbarSlideSpec) { risePx } + fadeOut(tween(120)) using
                null
        },
        contentAlignment = Alignment.BottomCenter,
        label = "selectionToolbar",
        contentKey = { it != null },
    ) { actions ->
        if (actions != null) SelectionToolbar(actions = actions, onAction = onAction)
    }
}

@PingogramPreviews
@Composable
private fun SelectionToolbarPreview() {
    PingogramPreview {
        SelectionToolbar(
            actions =
                persistentListOf(
                    ChatRowAction.Pin,
                    ChatRowAction.Mute,
                    ChatRowAction.MarkAsRead,
                    ChatRowAction.Archive,
                    ChatRowAction.AddToFolder,
                    ChatRowAction.Delete,
                ),
            onAction = {},
        )
    }
}
